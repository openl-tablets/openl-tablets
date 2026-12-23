package org.openl.rules.webstudio.web.repository.cache;

import java.io.IOException;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.security.SimpleGroup;
import org.openl.rules.security.SimpleUser;
import org.openl.rules.workspace.dtr.BranchedProject.BranchEntry;
import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.util.StringUtils;

@Slf4j
public class ProjectVersionCacheMonitor implements Runnable, InitializingBean {


    private ScheduledExecutorService scheduledPool;
    private ProjectVersionH2CacheDB projectVersionCacheDB;
    private ProjectVersionCacheManager projectVersionCacheManager;
    private DesignTimeRepository designRepository;
    @Setter
    private boolean enabled;

    private final Authentication relevantSystemWideGrantedAuthority;

    private static final long PERIOD = 10;

    public ProjectVersionCacheMonitor(GrantedAuthority relevantSystemWideGrantedAuthority) {
        var group = new SimpleGroup();
        group.setName(relevantSystemWideGrantedAuthority.getAuthority());
        var principal = SimpleUser.builder().setUsername("admin").setPrivileges(List.of(group)).build();
        this.relevantSystemWideGrantedAuthority = new UsernamePasswordAuthenticationToken(principal,
                "",
                principal.getAuthorities());
    }

    @Override
    public void run() {
        if (!enabled) {
            return;
        }
        var oldAuthentication = SecurityContextHolder.getContext().getAuthentication();
        try {
            SecurityContextHolder.getContext().setAuthentication(relevantSystemWideGrantedAuthority);
            try {
                // Read first: a change made while the index is built leaves it to be built again
                var changesSeen = projectVersionCacheManager.designChanges();
                if (!projectVersionCacheManager.isCacheCalculated()) {
                    recalculateDesignRepositoryCache(changesSeen);
                }
            } catch (Exception e) {
                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                log.error("Error during project caching", e);
            }
        } finally {
            SecurityContextHolder.getContext().setAuthentication(oldAuthentication);
        }
    }

    private void recalculateDesignRepositoryCache(long changesSeen) throws IOException, InterruptedException {
        Collection<? extends AProject> projects = designRepository.getProjects();
        for (AProject project : projects) {
            if (project.isDeleted()) {
                continue;
            }
            cacheDesignProject(project);
            Thread.yield();
        }
        projectVersionCacheManager.markCalculated(changesSeen);
    }

    private void cacheDesignProject(AProject project) throws IOException, InterruptedException {
        var repositoryId = project.getRepository().getId();
        var path = project.getRealPath();
        var indexed = projectVersionCacheDB.getIndexedStates(repositoryId, path);
        // Most files survive a revision untouched, so the versions of one project share their file hashes.
        var fileHashCache = new HashMap<String, String>();
        var sources = sourcesOf(project);
        for (ProjectSource source : sources) {
            var branch = source.branch();
            var last = indexed.get(branch);
            var home = indexed.get(sources.getFirst().branch());
            if (!source.state().equals(last) && cacheNewRevisions(source, fileHashCache, last, home)) {
                projectVersionCacheDB.saveIndexedState(repositoryId, path, branch, source.state());
                indexed.put(branch, source.state());
            }
        }
    }

    /**
     * The project in every branch that holds it, the home branch first. A branch mostly holds the revisions of the
     * home branch. Only a project that the branch changes has other revisions.
     */
    private List<ProjectSource> sourcesOf(AProject project) {
        var repository = project.getRepository();
        if (!repository.supports().branches()) {
            return List.of(new ProjectSource(project, "", IndexedState.of(project)));
        }
        return designRepository.getBranchedProject(repository.getId(), project.getName())
                .map(branchedProject -> Stream
                        .concat(Stream.of(branchedProject.homeEntry()), branchedProject.entries().values().stream())
                        .distinct()
                        .map(ProjectVersionCacheMonitor::sourceOf)
                        .toList())
                .orElse(List.of());
    }

    private static ProjectSource sourceOf(BranchEntry entry) {
        var project = entry.project();
        return new ProjectSource(project,
                ((BranchRepository) project.getRepository()).getBranch(),
                new IndexedState(project.getBusinessName(), entry.status().lastCommitRevision(), null));
    }

    /**
     * A project read from one branch.
     *
     * @param branch the branch, or an empty text for a repository without branches
     * @param state  the state the project is in now
     */
    private record ProjectSource(AProject project, String branch, IndexedState state) {
    }

    /**
     * Caches the revisions of the project that no indexed state has, the latest first.
     *
     * @param indexed the states whose revisions are cached, {@code null} for none
     * @return whether the cache holds every revision. A history that cannot be read is logged, and other projects are
     * still cached
     */
    private boolean cacheNewRevisions(ProjectSource source,
                                      Map<String, String> fileHashCache,
                                      @Nullable IndexedState... indexed) throws IOException, InterruptedException {
        List<FileData> revisions;
        try {
            revisions = newRevisions(source, indexed);
        } catch (IOException e) {
            log.error("Cannot read the history of the project '{}'.", source.project().getRealPath(), e);
            return false;
        }
        var cached = true;
        for (FileData revision : revisions.reversed()) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Project monitor cache task is interrupted.");
            }
            cached &= cacheRevisionIfAbsent(source, revision, fileHashCache);
        }
        return cached;
    }

    /**
     * The revisions that change the project and that no indexed state has. Only a repository with branches leaves out
     * the indexed ones. Any other repository tells the whole history.
     */
    private static List<FileData> newRevisions(ProjectSource source,
                                               @Nullable IndexedState... indexed) throws IOException {
        var project = source.project();
        var repository = project.getRepository();
        if (source.branch().isEmpty()) {
            return repository.supports().versions() ? repository.listHistory(project.getFolderPath()) : List.of();
        }
        var state = source.state();
        var head = Objects.requireNonNull(state.revision(), "A branch has a head.");
        var known = Stream.of(indexed)
                .filter(Objects::nonNull)
                .filter(other -> other.name().equals(state.name()))
                .map(IndexedState::revision)
                .distinct()
                .toList();
        return ((BranchRepository) repository).listNewRevisions(project.getRealPath(), known, head);
    }

    /** Caches the revision unless it is cached or deleted. Answers {@code false} when it cannot be read. */
    private boolean cacheRevisionIfAbsent(ProjectSource source,
                                          FileData revision,
                                          Map<String, String> fileHashCache) throws IOException {
        if (revision.isDeleted()) {
            return true;
        }
        var project = source.project();
        var hash = projectVersionCacheDB.getHash(project.getBusinessName(),
                revision.getVersion(),
                revision.getModifiedAt(),
                ProjectVersionH2CacheDB.RepoType.DESIGN);
        if (StringUtils.isNotEmpty(hash)) {
            return true;
        }
        var designProject = designRepository.getProjectByPath(project.getRepository().getId(),
                source.branch(),
                project.getRealPath(),
                revision.getVersion());
        if (designProject == null || designProject.isDeleted()) {
            return false;
        }
        return cacheProjectVersion(designProject, ProjectVersionH2CacheDB.RepoType.DESIGN, fileHashCache);
    }

    /**
     * Caches the version of the project. A version without a file to hash is left out: no deployment is built from it.
     *
     * @return {@code false} when a file cannot be read
     */
    boolean cacheProjectVersion(AProject project,
                                ProjectVersionH2CacheDB.RepoType repoType,
                                Map<String, String> fileHashCache) throws IOException {
        var hash = projectVersionCacheManager.computeHash(project, fileHashCache);
        if (hash == null) {
            return false;
        }
        if (!hash.isEmpty()) {
            projectVersionCacheDB.insertProject(project.getBusinessName(), project.getVersion(), hash, repoType);
        }
        return true;
    }

    public void setProjectVersionCacheDB(ProjectVersionH2CacheDB projectVersionCacheDB) {
        release();
        this.projectVersionCacheDB = projectVersionCacheDB;
    }

    public void setProjectVersionCacheManager(ProjectVersionCacheManager projectVersionCacheManager) {
        release();
        this.projectVersionCacheManager = projectVersionCacheManager;
    }

    public void setDesignRepository(DesignTimeRepository designRepository) {
        release();
        this.designRepository = designRepository;
    }

    @Override
    public void afterPropertiesSet() {
        if (projectVersionCacheDB != null && projectVersionCacheManager != null && designRepository != null) {
            scheduledPool = Executors.newSingleThreadScheduledExecutor(r -> {
                var t = Executors.defaultThreadFactory().newThread(r);
                t.setDaemon(true);
                return t;
            });
            scheduledPool.scheduleWithFixedDelay(this, 1, PERIOD, TimeUnit.SECONDS);
        }
    }

    /**
     * @see <a href=
     * "https://docs.oracle.com/javase/7/docs/api/java/util/concurrent/ExecutorService.html">ExecutorService</a>
     */
    public synchronized void release() {
        if (scheduledPool == null) {
            return;
        }
        scheduledPool.shutdown(); // Disable new tasks from being submitted
        try {
            // Wait a while for existing tasks to terminate
            if (!scheduledPool.awaitTermination(PERIOD * 3, TimeUnit.SECONDS)) {
                scheduledPool.shutdownNow(); // Cancel currently executing tasks
                // Wait a while for tasks to respond to being cancelled
                if (!scheduledPool.awaitTermination(PERIOD * 3, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Unable to terminate project version cache monitor task.");
                }
            }
        } catch (InterruptedException ie) {
            // (Re-)Cancel if current thread also interrupted
            scheduledPool.shutdownNow();
            // Preserve interrupt status
            Thread.currentThread().interrupt();
        }
        scheduledPool = null;
    }
}
