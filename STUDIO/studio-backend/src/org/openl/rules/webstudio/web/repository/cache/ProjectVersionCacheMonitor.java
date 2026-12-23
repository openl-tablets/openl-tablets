package org.openl.rules.webstudio.web.repository.cache;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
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
        var repository = project.getRepository();
        var repositoryId = repository.getId();
        var versions = new ArrayList<ProjectVersionSource>();
        if (repository.supports().branches()) {
            designRepository.getBranchedProject(repositoryId, project.getName())
                    .stream()
                    .flatMap(branchedProject -> branchedProject.entries().values().stream())
                    .map(BranchEntry::project)
                    .forEach(branchProject -> readRevisions(branchProject)
                            .forEach(revision -> versions.add(new ProjectVersionSource(branchProject, revision))));
        } else {
            readRevisions(project).forEach(revision -> versions.add(new ProjectVersionSource(project, revision)));
        }
        versions.sort(Comparator.comparing(source -> source.revision().getModifiedAt(), Comparator.reverseOrder()));
        // Most files survive a revision untouched, so the versions of one project share their file hashes.
        var fileHashCache = new HashMap<String, String>();
        for (ProjectVersionSource source : versions) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Project monitor cache task is interrupted.");
            }
            cacheVersionIfAbsent(source, fileHashCache);
        }
    }

    private void cacheVersionIfAbsent(ProjectVersionSource source,
                                      Map<String, String> fileHashCache) throws IOException {
        var branchProject = source.project();
        var revision = source.revision();
        if (revision.isDeleted()) {
            return;
        }
        var hash = projectVersionCacheDB.getHash(branchProject.getBusinessName(),
                revision.getVersion(),
                revision.getModifiedAt(),
                ProjectVersionH2CacheDB.RepoType.DESIGN);
        if (StringUtils.isEmpty(hash)) {
            var repo = branchProject.getRepository();
            String branch = repo.supports().branches() ? ((BranchRepository) repo).getBranch() : null;
            var designProject = designRepository.getProjectByPath(repo.getId(),
                    branch,
                    branchProject.getRealPath(),
                    revision.getVersion());
            if (designProject == null || designProject.isDeleted()) {
                return;
            }
            cacheProjectVersion(designProject, ProjectVersionH2CacheDB.RepoType.DESIGN, fileHashCache);
        }
    }

    /**
     * The revisions that change the project. A technical one is left out: it holds the project as the revision before
     * it does, and may be a commit of another project, as the head of a Git branch is.
     */
    private List<FileData> readRevisions(AProject project) {
        // Snapshot projects are long-lived. Read through a disposable view so a complete Git history is not retained
        // by every project/branch membership after the cache has been calculated.
        return new AProject(project.getRepository(), project.getFolderPath()).getHistoryFileDatas()
                .stream()
                .filter(revision -> !revision.isTechnicalRevision())
                .toList();
    }

    private record ProjectVersionSource(AProject project, FileData revision) {
    }

    void cacheProjectVersion(AProject project,
                             ProjectVersionH2CacheDB.RepoType repoType,
                             Map<String, String> fileHashCache) throws IOException {
        var hash = projectVersionCacheManager.computeHash(project, fileHashCache);
        projectVersionCacheDB.insertProject(project.getBusinessName(), project.getVersion(), hash, repoType);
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
