package org.openl.rules.workspace.dtr;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.Parameter;
import lombok.Synchronized;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.BranchStatus;
import org.openl.rules.repository.api.BranchTreeRevision;
import org.openl.rules.repository.api.FileData;

/**
 * Builds immutable repository-wide project snapshots from the current trees of every repository branch.
 *
 * <p>Repository scans run on threads of their own and never on a caller that reads a snapshot. One coordinator runs per
 * repository, so there are at most as many scans as repositories. Notifications that arrive while a build is running
 * are coalesced into a following pass.
 *
 * <p>A scan walks the trees of every branch and keeps a processor busy for as long as it takes, up to minutes in a
 * repository of hundreds of branches. It runs on a platform thread, which the operating system shares the processors
 * with: on a virtual thread it would hold one of the few carrier threads all virtual threads of the JVM share, and the
 * work that runs on them — the MCP requests, the trace debugger — would wait for the scans to end.
 *
 * <p>A failed branch keeps its last successful snapshot. The repository health becomes {@link IndexState#DEGRADED}
 * until a later scan succeeds. A branch whose tip changes during a scan is retried before write waiters complete.
 */
@Slf4j
public final class BranchedProjectIndexService implements AutoCloseable {

    private static final Pattern FOLDER_HASH = Pattern.compile("[0-9a-f]{64}");
    private static final String LIST_ERROR = "Repository branches cannot be indexed.";
    private static final String STATUS_ERROR = "Branch status cannot be resolved.";
    private static final String TREE_ERROR = "Branch content revision cannot be resolved.";
    private static final String SCAN_ERROR = "Branch content cannot be indexed.";
    /** How many branches the forks are read for before a change that waits is let in. */
    private static final int FORK_BATCH = 100;

    private final ExecutorService executor;
    private final Map<String, Coordinator> coordinators = new ConcurrentHashMap<>();
    private final AtomicBoolean closed = new AtomicBoolean();

    public BranchedProjectIndexService() {
        executor = Executors.newThreadPerTaskExecutor(Thread.ofPlatform().daemon().name("project-index-", 0).factory());
    }

    /**
     * Registers a repository and starts its initial index build.
     *
     * <p>The build publishes twice: an early snapshot with the default branch's projects mapped across every branch
     * that holds them, then a complete snapshot that also lists projects living only on non-default branches. Where
     * the branches holding such projects parted from the default branch (their forks) is read after that, and the
     * snapshot is published once more with the forks read.
     *
     * <p>{@code onPublished} runs after each build publishes so a reader can refresh, and is told whether the
     * snapshot differs from the one before it: a rebuild also runs for work that leaves the repository alone — opening
     * a project re-indexes and finds the same trees — and a reader that turns a publish into a notification of its own
     * has nothing to say about those. After the forks are read it runs only when they change what a project's origin
     * tells.
     *
     * @param repository     branch-capable design repository
     * @param discoveryPath  repository-relative path listed for projects
     * @param onPublished    runs after a snapshot is published, taking whether its content differs from the
     *                       previously published one
     * @return a stage completed after the first complete repository snapshot, which may not tell the forks yet
     */
    public CompletionStage<RepositorySnapshot> register(BranchRepository repository,
                                                        String discoveryPath,
                                                        Consumer<Boolean> onPublished) {
        ensureOpen();
        var coordinator = new Coordinator(repository, normalizeDiscoveryPath(discoveryPath), onPublished);
        var existing = coordinators.putIfAbsent(repository.getId(), coordinator);
        if (existing != null) {
            throw new IllegalStateException("Repository '%s' is already registered.".formatted(repository.getId()));
        }
        return coordinator.invalidateRepository();
    }

    /**
     * Returns the latest published snapshot.
     *
     * <p>Until the first build publishes, that is an empty placeholder. A snapshot published while health is
     * {@link IndexState#INDEXING} lists the default branch's projects across their branches, but not yet the
     * projects that live only on other branches.
     */
    public RepositorySnapshot getSnapshot(String repositoryId) {
        ensureOpen();
        var coordinator = coordinators.get(repositoryId);
        if (coordinator == null) {
            throw new IllegalArgumentException("Repository '%s' is not registered.".formatted(repositoryId));
        }
        return coordinator.snapshot.get();
    }

    /**
     * The folder a mapped project name identifies, or {@code null} when the name identifies none.
     *
     * <p>A mapped repository names a project {@code businessName:folderHash}, so the folder is what the name ends
     * with. A name whose ending is not such a hash is a plain project name, even when it contains a colon.
     */
    public static @Nullable String folderOf(String name) {
        var separator = name.lastIndexOf(':');
        if (separator < 0) {
            return null;
        }
        var folder = name.substring(separator + 1);
        return FOLDER_HASH.matcher(folder).matches() ? folder : null;
    }

    /**
     * Schedules a batched repository refresh.
     */
    public CompletionStage<RepositorySnapshot> invalidateRepository(String repositoryId) {
        return coordinator(repositoryId).invalidateRepository();
    }

    /**
     * Schedules a targeted branch refresh.
     *
     * <p>The returned stage completes only after that branch is published, or exceptionally when the branch cannot
     * be indexed. A tip change detected during the scan is retried automatically.
     */
    public CompletionStage<RepositorySnapshot> invalidateBranch(String repositoryId, String branch) {
        return coordinator(repositoryId).invalidateBranch(branch);
    }

    /**
     * Stops pending work and prevents the work in flight from publishing.
     */
    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        coordinators.values().forEach(Coordinator::stop);
        coordinators.clear();
        executor.shutdownNow();
    }

    private Coordinator coordinator(String repositoryId) {
        ensureOpen();
        var coordinator = coordinators.get(repositoryId);
        if (coordinator == null) {
            throw new IllegalArgumentException("Repository '%s' is not registered.".formatted(repositoryId));
        }
        return coordinator;
    }

    private void ensureOpen() {
        if (closed.get()) {
            throw new IllegalStateException("The branched project index is closed.");
        }
    }

    private static String normalizeDiscoveryPath(@Nullable String path) {
        if (path == null || path.isEmpty() || path.endsWith("/")) {
            return path == null ? "" : path;
        }
        return path + "/";
    }

    public enum IndexState {
        @JsonProperty("indexing")
        INDEXING,
        @JsonProperty("ready")
        READY,
        @JsonProperty("degraded")
        DEGRADED
    }

    /**
     * Safe index diagnostics. Error values never contain repository URLs, credentials, or exception messages.
     */
    public record IndexHealth(
            @Parameter(description = "Current state of the cross-branch project index")
            @NonNull IndexState state,
            @Parameter(description = "Branches whose latest content could not be indexed")
            @NonNull Set<@NonNull String> failedBranches,
            @Parameter(description = "Safe summary of the latest indexing failure")
            @Nullable String lastError) {
        public IndexHealth {
            Objects.requireNonNull(state);
            failedBranches = Collections.unmodifiableSet(new LinkedHashSet<>(Objects.requireNonNull(failedBranches)));
        }

        private static IndexHealth indexing() {
            return new IndexHealth(IndexState.INDEXING, Set.of(), null);
        }
    }

    /**
     * One project as verified in one branch tree.
     */
    public record BranchProject(@NonNull String externalName,
                                @NonNull String externalPath,
                                @NonNull String internalPath,
                                @NonNull String branch,
                                @NonNull BranchRepository repository,
                                @NonNull FileData fileData) {
        public BranchProject {
            Objects.requireNonNull(externalName);
            Objects.requireNonNull(externalPath);
            Objects.requireNonNull(internalPath);
            Objects.requireNonNull(branch);
            Objects.requireNonNull(repository);
            Objects.requireNonNull(fileData);
        }
    }

    /**
     * Projects verified at one branch tip.
     *
     * @param fork where the branch parted from the default branch, told only for a branch that holds a project the
     *             default branch does not
     */
    public record BranchSnapshot(@NonNull String branch,
                                 @NonNull BranchStatus status,
                                 @Nullable String treeRevision,
                                 @NonNull Map<@NonNull String, @NonNull BranchProject> projects,
                                 @Nullable BranchFork fork) {
        public BranchSnapshot {
            Objects.requireNonNull(branch);
            Objects.requireNonNull(status);
            projects = immutableMap(projects);
        }

        /**
         * Whether the default branch held the project, by its folder, where this branch parted from it.
         *
         * <p>It is told for a project the default branch did not hold when the fork was read: such a project was
         * removed from the default branch, or moved to another folder there, after the branch parted from it. Until
         * the fork is read again, it may still tell of a project the default branch has taken back; the origin of a
         * project the default branch holds never asks it.
         *
         * @return {@code null} when it is not known: the fork could not be read, the branch shares no history with
         * the default branch, or the default branch held the project when the fork was read
         */
        public @Nullable Boolean heldAtFork(@NonNull String project) {
            return fork == null ? null : fork.heldAtFork().get(project);
        }

        private BranchSnapshot withFork(@Nullable BranchFork fork) {
            return Objects.equals(this.fork, fork)
                    ? this
                    : new BranchSnapshot(branch, status, treeRevision, projects, fork);
        }
    }

    /**
     * Where a branch parted from the default branch: the commit it was created from, or the one it was last merged
     * into the default branch at. Merging the default branch into the branch does not move it.
     *
     * @param tip        the branch tip it was told for
     * @param baseTip    the default branch tip it was told for
     * @param forkPoint  the commit the branch parted at, or {@code null} when its history never reaches the default
     *                   branch's, or the fork could not be read
     * @param heldAtFork the folders of the branch's projects missing from the default branch, each with whether the
     *                   default branch held it at that commit
     */
    public record BranchFork(@NonNull String tip,
                             @NonNull String baseTip,
                             @Nullable String forkPoint,
                             @NonNull Map<@NonNull String, @NonNull Boolean> heldAtFork) {
        public BranchFork {
            Objects.requireNonNull(tip);
            Objects.requireNonNull(baseTip);
            heldAtFork = Map.copyOf(heldAtFork);
        }

        /** A fork that tells nothing for the tips: the branch never reaches the default branch, or it cannot be read. */
        private static BranchFork unknown(String tip, String baseTip) {
            return new BranchFork(tip, baseTip, null, Map.of());
        }

        /** Whether it was told for these tips, so it still holds. */
        private boolean toldFor(BranchSnapshot branch, BranchSnapshot base) {
            return tip.equals(branch.status().lastCommitRevision())
                    && baseTip.equals(base.status().lastCommitRevision());
        }
    }

    /**
     * A logical project and all branches whose current trees contain it.
     */
    public record ProjectSnapshot(@NonNull String name,
                                  @NonNull String homeBranch,
                                  @NonNull Map<@NonNull String, @NonNull BranchProject> entries) {
        public ProjectSnapshot {
            Objects.requireNonNull(name);
            Objects.requireNonNull(homeBranch);
            entries = immutableMap(entries);
        }

        public Set<String> branches() {
            return entries.keySet();
        }

        public BranchProject homeEntry() {
            return Objects.requireNonNull(entries.get(homeBranch));
        }

        public Optional<BranchProject> entry(String branch) {
            return Optional.ofNullable(entries.get(branch));
        }
    }

    /**
     * The atomically published project index for one design repository.
     *
     * @param branches  every indexed branch, by branch name
     * @param projects  the repository's logical projects, by the internal folder each one lives in
     * @param published whether a build already replaced the placeholder every repository starts with
     */
    public record RepositorySnapshot(@NonNull String repositoryId,
                                     @NonNull Map<@NonNull String, @NonNull BranchSnapshot> branches,
                                     @NonNull Map<@NonNull String, @NonNull ProjectSnapshot> projects,
                                     @NonNull IndexHealth health,
                                     boolean published) {
        public RepositorySnapshot {
            Objects.requireNonNull(repositoryId);
            branches = immutableMap(branches);
            projects = immutableMap(projects);
            Objects.requireNonNull(health);
        }

        private static RepositorySnapshot indexing(String repositoryId) {
            return new RepositorySnapshot(repositoryId, Map.of(), Map.of(), IndexHealth.indexing(), false);
        }

        /**
         * The project the given name refers to.
         *
         * <p>A name is what a branch calls a project, not what identifies it, so a plain name may be shown by
         * more than one project and then answers with the first in display order. A mapped name carries the
         * folder, which does identify, and is matched on it whichever branch the name was taken from.
         */
        public Optional<ProjectSnapshot> project(String name) {
            var folder = folderOf(name);
            if (folder != null) {
                return projects.values()
                        .stream()
                        .filter(project -> project.entries()
                                .values()
                                .stream()
                                .anyMatch(entry -> folder.equals(folderOf(entry.externalName()))))
                        .findFirst();
            }
            return projects.values()
                    .stream()
                    .filter(project -> project.name().equalsIgnoreCase(name))
                    .findFirst();
        }

        /**
         * The branch the configured name refers to, spelled as the repository spells the ref; the configured name
         * when no indexed branch matches it. Branch names are matched ignoring case, as the home branch matches the
         * default one.
         */
        public String actualBranch(String configured) {
            return Branches.actualOrConfigured(branches.keySet(), configured);
        }

        /** This snapshot with other snapshots of its branches, its projects unchanged. */
        private RepositorySnapshot withBranches(Map<String, BranchSnapshot> branches) {
            return new RepositorySnapshot(repositoryId, branches, projects, health, published);
        }
    }

    private final class Coordinator {
        private final BranchRepository repository;
        private final String discoveryPath;
        private final String revisionPath;
        private final Consumer<Boolean> onPublished;
        private final AtomicReference<RepositorySnapshot> snapshot;
        private final Object monitor = new Object();
        private final Set<String> dirtyBranches = new HashSet<>();
        private final List<Waiter> waiters = new ArrayList<>();

        private boolean dirtyRepository;
        private boolean scheduled;
        private boolean stopped;
        private long invalidationSequence;

        private Coordinator(BranchRepository repository, String discoveryPath, Consumer<Boolean> onPublished) {
            this.repository = repository;
            this.discoveryPath = discoveryPath;
            this.onPublished = onPublished;
            revisionPath = getRevisionPath(repository, discoveryPath);
            snapshot = new AtomicReference<>(RepositorySnapshot.indexing(repository.getId()));
        }

        private CompletionStage<RepositorySnapshot> invalidateRepository() {
            var future = new CompletableFuture<RepositorySnapshot>();
            synchronized (monitor) {
                rejectIfStopped(future);
                if (future.isDone()) {
                    return future;
                }
                dirtyRepository = true;
                waiters.add(new Waiter(null, ++invalidationSequence, future));
            }
            schedule();
            return future;
        }

        private CompletionStage<RepositorySnapshot> invalidateBranch(String branch) {
            Objects.requireNonNull(branch);
            var future = new CompletableFuture<RepositorySnapshot>();
            synchronized (monitor) {
                rejectIfStopped(future);
                if (future.isDone()) {
                    return future;
                }
                dirtyBranches.add(branch);
                waiters.add(new Waiter(branch, ++invalidationSequence, future));
            }
            schedule();
            return future;
        }

        private void schedule() {
            synchronized (monitor) {
                if (scheduled) {
                    return;
                }
                scheduled = true;
            }
            try {
                executor.execute(this::run);
            } catch (RejectedExecutionException e) {
                stop();
            }
        }

        private void run() {
            var ended = false;
            try {
                index();
                ended = true;
            } finally {
                // Whatever broke the pass, the coordinator must not stay marked as running: a later
                // invalidation has to be able to schedule it again.
                if (!ended) {
                    synchronized (monitor) {
                        scheduled = false;
                    }
                }
            }
        }

        /**
         * Builds the snapshots until no change waits. The pass is marked as ended together with finding no change
         * waits, so a change told right after is scheduled anew rather than left for a pass that has ended.
         */
        private void index() {
            while (true) {
                Work work;
                synchronized (monitor) {
                    if (stopped || abandoned() || !dirtyRepository && dirtyBranches.isEmpty()) {
                        scheduled = false;
                        return;
                    }
                    work = new Work(Set.copyOf(dirtyBranches), invalidationSequence);
                    dirtyRepository = false;
                    dirtyBranches.clear();
                }

                var outcome = build(work);
                List<WaiterCompletion> completions;
                RepositorySnapshot previous;
                synchronized (monitor) {
                    // An abandoned pass stopped part-way through the branches, so its result describes less than
                    // the repository holds and must never replace the published snapshot.
                    if (stopped || abandoned()) {
                        continue;
                    }
                    previous = snapshot.getAndSet(outcome.snapshot());
                    dirtyBranches.addAll(outcome.retryBranches());
                    completions = collectWaiterCompletions(work, outcome);
                }
                notifyPublished(previous, outcome.snapshot());
                completions.forEach(WaiterCompletion::complete);
                if (!outcome.staleForks().isEmpty()) {
                    publishForks(outcome.snapshot(), outcome.staleForks());
                }
            }
        }

        /**
         * Reads the forks the published build carried for tips that have moved, and publishes them in its place.
         *
         * <p>It runs after the build is published, so a write that waits for its branch never waits for the history
         * walks. A change that arrives meanwhile stops the reading after the batch in hand: the forks read so far are
         * published, and the next build carries them and reads the rest after it. Every pass reads a batch at least,
         * so steady writes never keep the forks from being read. Readers are told only when an answer about a
         * project changes, not for forks told anew for moved tips.
         */
        private void publishForks(RepositorySnapshot built, Set<String> stale) {
            if (abandoned()) {
                return;
            }
            var read = readForks(built, stale);
            synchronized (monitor) {
                if (stopped || abandoned() || snapshot.get() != built) {
                    return;
                }
                snapshot.set(read);
            }
            if (!sameAnswers(built, read)) {
                notifyPublished(built, read);
            }
        }

        /** Whether reading forks must stop: the pass is given up, or a change waits for the next build. */
        @Synchronized("monitor")
        private boolean forksGiveWay() {
            return stopped || abandoned() || dirtyRepository || !dirtyBranches.isEmpty();
        }

        /**
         * Whether the pass must give up before the next branch. Closing the index and interrupting the thread that
         * carries the scan mean the same thing, and a repository with many branches takes long enough that waiting
         * for the whole pass to end would hold the repository open well past shutdown.
         *
         * <p>The interrupt is left set, so the thread still ends as interrupted.
         */
        private boolean abandoned() {
            return closed.get() || Thread.currentThread().isInterrupted();
        }

        /**
         * Tells the reader that a snapshot is available, and whether it holds anything the previous one
         * did not.
         *
         * <p>A rebuild runs on everything the repository reports, including work that leaves its content
         * alone — opening a project in a workspace re-indexes and finds the same trees — and the reader
         * decides for itself what an unchanged snapshot is worth.
         *
         * <p>A reader that fails to take a snapshot must not stop the repository from being indexed, so its
         * failure is reported and the pass continues.
         */
        private void notifyPublished(RepositorySnapshot previous, RepositorySnapshot published) {
            try {
                onPublished.accept(!published.equals(previous));
            } catch (RuntimeException e) {
                log.error("Failed to publish the project index of repository '{}'.", repository.getId(), e);
            }
        }

        private BuildOutcome build(Work work) {
            var previous = snapshot.get();
            List<String> branchNames;
            try {
                branchNames = new ArrayList<>(repository.listBranches());
                branchNames.sort(Branches.ORDER);
            } catch (Exception e) {
                log.error("Failed to list branches for repository '{}'.", repository.getId(), e);
                var degraded = withHealth(previous, Map.of("", LIST_ERROR));
                return new BuildOutcome(degraded, Set.of(), Set.of(), Map.of("", LIST_ERROR), Set.of());
            }

            Map<String, BranchStatus> statuses;
            try {
                statuses = repository.getBranchStatuses(branchNames);
            } catch (Exception e) {
                log.error("Failed to read branch statuses for repository '{}'.", repository.getId(), e);
                var degraded = withHealth(previous, Map.of("", STATUS_ERROR));
                return new BuildOutcome(degraded, Set.of(), Set.of(), Map.of("", STATUS_ERROR), Set.of());
            }

            var actualBranches = new LinkedHashSet<>(branchNames);
            var nextBranches = new HashMap<String, BranchSnapshot>();
            previous.branches().forEach((branch, value) -> {
                if (actualBranches.contains(branch)) {
                    nextBranches.put(branch, value);
                }
            });

            var failures = new LinkedHashMap<String, String>();
            var candidates = new ArrayList<String>();
            var succeeded = new HashSet<String>();
            work.branches().stream()
                    .filter(branch -> !actualBranches.contains(branch))
                    .forEach(succeeded::add);
            for (String branch : branchNames) {
                var status = statuses.get(branch);
                if (status == null) {
                    failures.put(branch, STATUS_ERROR);
                    continue;
                }
                var old = previous.branches().get(branch);
                if (old == null
                        || work.branches().contains(branch)
                        || !old.status().lastCommitRevision().equals(status.lastCommitRevision())) {
                    candidates.add(branch);
                } else {
                    succeeded.add(branch);
                }
            }

            var revisions = readTreeRevisions(candidates, failures);

            var retryBranches = new HashSet<String>();
            var scan = new ScanState(previous, statuses, revisions, nextBranches, failures, succeeded, retryBranches);

            // Phase 1: index the default branch first, then map its projects onto every branch that holds them, so
            // those projects appear across all their branches before the slower discovery of the rest runs. Only the
            // first build has nothing to show yet; later ones already serve a full snapshot and skip the early pass.
            var baseBranch = resolveBaseBranch(branchNames);
            if (candidates.remove(baseBranch)) {
                scanCandidate(baseBranch, scan);
                if (!previous.published()) {
                    publishIntermediate(intermediateSnapshot(branchNames, baseBranch, scan));
                }
            }

            // Phase 2: index the remaining branches, surfacing projects that live only on non-default branches.
            for (String branch : candidates) {
                scanCandidate(branch, scan);
            }

            return finish(branchNames, baseBranch, scan);
        }

        /**
         * Reads the tree revisions of the candidate branches. When they cannot be read, every candidate is recorded
         * as failed and no revision is returned.
         */
        private Map<String, BranchTreeRevision> readTreeRevisions(List<String> candidates,
                                                                  Map<String, String> failures) {
            Map<String, BranchTreeRevision> revisions = Map.of();
            if (!candidates.isEmpty()) {
                try {
                    revisions = repository.getBranchTreeRevisions(candidates, revisionPath);
                } catch (Exception e) {
                    log.error("Failed to read branch tree revisions for repository '{}'.", repository.getId(), e);
                    candidates.forEach(branch -> failures.put(branch, TREE_ERROR));
                }
            }
            return revisions;
        }

        /**
         * Indexes one branch: reuses the previous snapshot when its tree is unchanged, otherwise scans it and retries
         * if the branch tip moved while the scan ran.
         */
        private void scanCandidate(String branch, ScanState scan) {
            if (abandoned() || scan.failures().containsKey(branch)) {
                return;
            }
            var status = scan.statuses().get(branch);
            var revision = scan.revisions().get(branch);
            var old = revision == null ? null : scan.previous().branches().get(branch);
            if (revision == null) {
                scan.failures().put(branch, TREE_ERROR);
            } else if (old != null && canReuse(old, status, revision)) {
                scan.nextBranches().put(branch,
                        new BranchSnapshot(branch, status, revision.treeRevision(), old.projects(), null));
                scan.succeeded().add(branch);
            } else {
                try {
                    var scanned = scanBranch(branch, status, revision.treeRevision());
                    var verified = repository.getBranchStatuses(List.of(branch)).get(branch);
                    if (verified == null || !status.lastCommitRevision().equals(verified.lastCommitRevision())) {
                        scan.retryBranches().add(branch);
                    } else {
                        scan.nextBranches().put(branch, scanned);
                        scan.succeeded().add(branch);
                    }
                } catch (Exception e) {
                    log.error("Failed to index branch '{}' in repository '{}'.", branch, repository.getId(), e);
                    scan.failures().put(branch, SCAN_ERROR);
                }
            }
        }

        private BuildOutcome finish(List<String> branchNames, String baseBranch, ScanState scan) {
            var healthFailures = new LinkedHashMap<>(scan.failures());
            scan.retryBranches().forEach(branch -> healthFailures.put(branch, "Branch changed while it was indexed."));
            var health = healthFailures.isEmpty()
                    ? new IndexHealth(IndexState.READY, Set.of(), null)
                    : new IndexHealth(IndexState.DEGRADED, failedBranchNames(healthFailures), lastError(healthFailures));
            var built = snapshotOf(orderBranches(branchNames, scan.nextBranches()), health);
            var carried = carryForks(built, baseBranch, scan.previous());
            return new BuildOutcome(built.withBranches(carried.branches()),
                    scan.succeeded(),
                    scan.retryBranches(),
                    scan.failures(),
                    carried.stale());
        }

        /**
         * Gives each branch that holds a project the default branch does not the fork it had, and names those whose
         * fork was told for tips that have moved since, or was never told. A build reads no history: those forks are
         * read by {@link #publishForks} once the build is published.
         */
        private Forks carryForks(RepositorySnapshot built, String baseBranch, RepositorySnapshot previous) {
            var holdingOutside = holdingOutside(built.projects(), built.branches(), baseBranch);
            var base = built.branches().get(baseBranch);
            var result = new LinkedHashMap<String, BranchSnapshot>();
            var stale = new HashSet<String>();
            for (var value : built.branches().values()) {
                var outside = holdingOutside.contains(value.branch());
                var fork = outside ? forkIn(previous, value.branch()) : null;
                if (outside && (fork == null || !fork.toldFor(value, base))) {
                    stale.add(value.branch());
                }
                result.put(value.branch(), value.withFork(fork));
            }
            return new Forks(result, stale);
        }

        /**
         * The built snapshot with its out-of-date forks read again.
         *
         * <p>The branches whose tips moved are read in batches: the fork points of a batch are found together, then
         * each fork point is read for the projects of its branch, each in its own folder by the mapping of that
         * branch. A fork point already read for the same projects is not read again, so a moved default branch costs
         * the fork points only. A branch whose history shares nothing with the default branch gets a fork that tells
         * nothing. A branch whose fork cannot be read gets a fork that tells nothing for its tips too, read again
         * once a tip moves: the fork it had may tell of a fork point the branch no longer parts at, and reading it
         * again on every build would repeat the failing walk.
         *
         * <p>Reading stops after a batch when the pass is given up or a change waits, so a write waits for one batch
         * at most; the first batch is always read. The forks of the other branches stay as they were.
         */
        private RepositorySnapshot readForks(RepositorySnapshot built, Set<String> stale) {
            // A branch holds a project the default branch does not only when the default branch is indexed.
            var base = built.branches().get(built.actualBranch(repository.getBaseBranch()));
            var pending = built.branches()
                    .values()
                    .stream()
                    .filter(branch -> stale.contains(branch.branch()))
                    .toList();
            var baseTip = tipOf(base);
            var branches = new LinkedHashMap<>(built.branches());
            for (var from = 0; from < pending.size(); from += FORK_BATCH) {
                if (from > 0 && forksGiveWay()) {
                    break;
                }
                var batch = pending.subList(from, Math.min(from + FORK_BATCH, pending.size()));
                readBatch(batch, base, baseTip).forEach(branch -> branches.put(branch.branch(), branch));
            }
            return built.withBranches(branches);
        }

        /** Whether every project of every branch gets the same answer about its fork from both snapshots. */
        private static boolean sameAnswers(RepositorySnapshot before, RepositorySnapshot after) {
            return after.branches()
                    .values()
                    .stream()
                    .allMatch(branch -> heldAtFork(before.branches().get(branch.branch())).equals(heldAtFork(branch)));
        }

        /** What the fork of the branch tells about its projects: nothing when it has none. */
        private static Map<String, Boolean> heldAtFork(BranchSnapshot branch) {
            return branch.fork() == null ? Map.of() : branch.fork().heldAtFork();
        }

        /** The fork the branch has in the snapshot. */
        private static @Nullable BranchFork forkIn(RepositorySnapshot snapshot, String branch) {
            return Optional.ofNullable(snapshot.branches().get(branch)).map(BranchSnapshot::fork).orElse(null);
        }

        /**
         * The branches that hold a project the default branch does not, told by the projects the default branch has
         * no entry of. None without the default branch.
         */
        private static Set<String> holdingOutside(Map<String, ProjectSnapshot> projects,
                                                  Map<String, BranchSnapshot> branches,
                                                  String baseBranch) {
            if (!branches.containsKey(baseBranch)) {
                return Set.of();
            }
            var result = new HashSet<String>();
            projects.values()
                    .stream()
                    .map(ProjectSnapshot::entries)
                    .filter(entries -> !entries.containsKey(baseBranch))
                    .forEach(entries -> result.addAll(entries.keySet()));
            return result;
        }

        /** The folders of the branch's projects that the default branch does not hold. */
        private static Set<String> outsideOf(BranchSnapshot branch, BranchSnapshot base) {
            var outside = new LinkedHashSet<>(branch.projects().keySet());
            outside.removeAll(base.projects().keySet());
            return outside;
        }

        /**
         * The branches of a batch with their forks read, up to the branch the pass is given up at.
         *
         * <p>The fork points of the batch are found together. When they cannot be, each branch is asked alone, so a
         * branch whose history cannot be read keeps no other branch of the batch from its fork.
         */
        private List<BranchSnapshot> readBatch(List<BranchSnapshot> batch, BranchSnapshot base, String baseTip) {
            var together = batch.size() > 1 ? forkPointsTogether(batch, baseTip) : null;
            var failures = new LinkedHashMap<String, Exception>();
            var read = new ArrayList<BranchSnapshot>();
            for (var branch : batch) {
                if (abandoned()) {
                    break;
                }
                var fork = together == null
                        ? forkAlone(branch, base, baseTip, failures)
                        : forkOf(branch, outsideOf(branch, base), baseTip, together.get(tipOf(branch)));
                read.add(branch.withFork(fork));
            }
            if (!failures.isEmpty() && !abandoned()) {
                log.warn("Failed to find where branches {} parted from the default branch in repository '{}'.",
                        failures.keySet(),
                        repository.getId(),
                        failures.values().iterator().next());
            }
            return read;
        }

        /** The fork points of the branches of a batch, or {@code null} when they cannot be read together. */
        private @Nullable Map<String, String> forkPointsTogether(List<BranchSnapshot> batch, String baseTip) {
            try {
                return forkPointsOf(batch, baseTip);
            } catch (IOException | RuntimeException e) {
                log.debug("The fork points of a batch cannot be read together in repository '{}'.",
                        repository.getId(),
                        e);
                return null;
            }
        }

        /**
         * The fork of a branch whose fork point is asked alone: one that tells nothing when it cannot be read, the
         * failure kept by the branch name.
         */
        private BranchFork forkAlone(BranchSnapshot branch,
                                               BranchSnapshot base,
                                               String baseTip,
                                               Map<String, Exception> failures) {
            try {
                var forkPoints = forkPointsOf(List.of(branch), baseTip);
                return forkOf(branch, outsideOf(branch, base), baseTip, forkPoints.get(tipOf(branch)));
            } catch (IOException | RuntimeException e) {
                failures.put(branch.branch(), e);
                return BranchFork.unknown(tipOf(branch), baseTip);
            }
        }

        /** The fork point of each branch tip with the default branch tip, a tip without one left out. */
        private Map<String, String> forkPointsOf(List<BranchSnapshot> branches, String baseTip) throws IOException {
            var tips = branches.stream()
                    .map(Coordinator::tipOf)
                    .collect(Collectors.toSet());
            return repository.getForkPoints(tips, baseTip);
        }

        private static String tipOf(BranchSnapshot branch) {
            return branch.status().lastCommitRevision();
        }

        /**
         * The fork of one branch: which of the given projects its fork point with the default branch holds. The
         * projects its fork already tells for the same fork point are taken from it. A branch without a fork point
         * gets a fork that tells nothing about its projects, as does one whose fork point cannot be read.
         */
        private BranchFork forkOf(BranchSnapshot branch,
                                  Set<String> outside,
                                  String baseTip,
                                  @Nullable String forkPoint) {
            var tip = tipOf(branch);
            if (forkPoint == null) {
                return BranchFork.unknown(tip, baseTip);
            }
            var earlier = branch.fork();
            if (earlier != null && forkPoint.equals(earlier.forkPoint())
                    && earlier.heldAtFork().keySet().containsAll(outside)) {
                var held = new HashMap<String, Boolean>();
                outside.forEach(folder -> held.put(folder, earlier.heldAtFork().get(folder)));
                return new BranchFork(tip, baseTip, forkPoint, held);
            }
            var folderByPath = new HashMap<String, String>();
            outside.forEach(folder -> folderByPath.put(branch.projects().get(folder).externalPath(), folder));
            // Every project of a branch is read through the view of that branch, whose mapping knows its folder.
            var view = branch.projects().get(outside.iterator().next()).repository();
            try {
                var present = view.getPresentPaths(List.of(forkPoint), folderByPath.keySet()).get(forkPoint);
                if (present == null) {
                    return BranchFork.unknown(tip, baseTip);
                }
                var held = new HashMap<String, Boolean>();
                folderByPath.forEach((path, folder) -> held.put(folder, present.contains(path)));
                return new BranchFork(tip, baseTip, forkPoint, held);
            } catch (Exception e) {
                log.warn("Failed to read where branch '{}' parted from the default branch in repository '{}'.",
                        branch.branch(), repository.getId(), e);
                return BranchFork.unknown(tip, baseTip);
            }
        }

        /**
         * The early snapshot: the branches indexed so far, plus the default branch's projects mapped onto every other
         * branch whose tree still holds them. It reports {@link IndexState#INDEXING} because Phase 2 has not run yet.
         */
        private RepositorySnapshot intermediateSnapshot(List<String> branchNames, String baseBranch, ScanState scan) {
            var branches = new LinkedHashMap<>(scan.nextBranches());
            var baseSnapshot = branches.get(baseBranch);
            if (baseSnapshot != null && !baseSnapshot.projects().isEmpty()) {
                branches.putAll(baseProjectMembership(baseSnapshot, branchNames, baseBranch, scan));
            }
            return snapshotOf(orderBranches(branchNames, branches), IndexHealth.indexing());
        }

        private RepositorySnapshot snapshotOf(Map<String, BranchSnapshot> branches, IndexHealth health) {
            return new RepositorySnapshot(repository.getId(),
                    branches,
                    buildProjects(branches.values(), repository.getBaseBranch()),
                    health,
                    true);
        }

        /**
         * Maps each default-branch project onto every not-yet-indexed branch whose tree still holds it, so those
         * projects are listed across their branches before the branches themselves are scanned.
         */
        private Map<String, BranchSnapshot> baseProjectMembership(BranchSnapshot baseSnapshot,
                                                                  List<String> branchNames,
                                                                  String baseBranch,
                                                                  ScanState scan) {
            var statuses = scan.statuses();
            var branches = branchNames.stream()
                    .filter(branch -> !branch.equals(baseBranch))
                    .filter(branch -> statuses.get(branch) != null)
                    .filter(branch -> !scan.nextBranches().containsKey(branch))
                    .toList();
            if (branches.isEmpty()) {
                return Map.of();
            }

            var result = new LinkedHashMap<String, BranchSnapshot>();
            membership(branches, baseSnapshot, scan).forEach((branch, present) -> {
                if (!present.isEmpty()) {
                    selectBranch(branch).ifPresent(view -> result.put(branch,
                            memberSnapshot(baseSnapshot, present, branch, statuses.get(branch), view)));
                }
            });
            return result;
        }

        /** The branch listed with the default-branch projects its tree holds, before the branch itself is scanned. */
        private static BranchSnapshot memberSnapshot(BranchSnapshot baseSnapshot,
                                                     Set<String> presentPaths,
                                                     String branch,
                                                     BranchStatus status,
                                                     BranchRepository view) {
            var projects = new LinkedHashMap<String, BranchProject>();
            baseSnapshot.projects().forEach((key, baseProject) -> {
                if (presentPaths.contains(baseProject.externalPath())) {
                    projects.put(key, new BranchProject(baseProject.externalName(),
                            baseProject.externalPath(),
                            baseProject.internalPath(),
                            branch,
                            view,
                            branchFileData(baseProject.fileData(), branch, status)));
                }
            });
            return new BranchSnapshot(branch, status, null, projects, null);
        }

        /**
         * Tells, for each branch, the paths of the default-branch projects its current tree holds.
         *
         * <p>A branch whose discovery tree is the same as the default branch's holds every project of the default
         * branch, and a branch without the discovery folder holds none, so neither is looked up. The other branches
         * are looked up together at their tips, with one read of each tip that branches share.
         *
         * <p>When the lookup fails, those branches hold none of the projects until they are scanned.
         */
        private Map<String, Set<String>> membership(List<String> branches,
                                                    BranchSnapshot baseSnapshot,
                                                    ScanState scan) {
            var paths = baseSnapshot.projects()
                    .values()
                    .stream()
                    .map(BranchProject::externalPath)
                    .collect(Collectors.toSet());
            var result = new HashMap<String, Set<String>>();
            var branchesByTip = new HashMap<String, List<String>>();
            for (var branch : branches) {
                var revision = scan.revisions().get(branch);
                if (sameTree(baseSnapshot, revision)) {
                    result.put(branch, paths);
                } else if (revision == null || revision.treeRevision() != null) {
                    var tip = scan.statuses().get(branch).lastCommitRevision();
                    branchesByTip.computeIfAbsent(tip, ignored -> new ArrayList<>()).add(branch);
                }
            }
            if (!branchesByTip.isEmpty()) {
                try {
                    repository.getPresentPaths(branchesByTip.keySet(), paths)
                            .forEach((tip, present) -> branchesByTip.get(tip)
                                    .forEach(branch -> result.put(branch, present)));
                } catch (Exception e) {
                    log.warn("Failed to map the projects of the default branch across branches in repository '{}'.",
                            repository.getId(), e);
                }
            }
            return result;
        }

        private static boolean sameTree(BranchSnapshot baseSnapshot, @Nullable BranchTreeRevision revision) {
            var baseTree = baseSnapshot.treeRevision();
            return baseTree != null && revision != null && baseTree.equals(revision.treeRevision());
        }

        private Optional<BranchRepository> selectBranch(String branch) {
            try {
                return Optional.of(repository.forBranch(branch));
            } catch (IOException e) {
                log.warn("Failed to select branch '{}' in repository '{}'.", branch, repository.getId(), e);
                return Optional.empty();
            }
        }

        private void publishIntermediate(RepositorySnapshot intermediate) {
            if (intermediate.projects().isEmpty()) {
                // Nothing to show yet: keep the placeholder so readers stay on the configured-branch listing.
                return;
            }
            RepositorySnapshot previous;
            synchronized (monitor) {
                if (stopped || abandoned()) {
                    return;
                }
                previous = snapshot.getAndSet(intermediate);
            }
            notifyPublished(previous, intermediate);
        }

        private String resolveBaseBranch(List<String> branchNames) {
            return Branches.actualOrConfigured(branchNames, repository.getBaseBranch());
        }

        private static boolean canReuse(BranchSnapshot old, BranchStatus status, BranchTreeRevision revision) {
            if (!Objects.equals(old.treeRevision(), revision.treeRevision())) {
                return false;
            }
            var sameTip = old.status().lastCommitRevision().equals(status.lastCommitRevision());
            return sameTip || !revision.tipAffectsPath();
        }

        private BranchSnapshot scanBranch(String branch,
                                          BranchStatus status,
                                          @Nullable String treeRevision) throws IOException {
            var branchRepository = repository.forBranch(branch);
            Collection<FileData> files = branchRepository.supports().folders()
                    ? branchRepository.listFolders(discoveryPath)
                    : branchRepository.list(discoveryPath);
            var sortedFiles = new ArrayList<>(files);
            sortedFiles.sort(Comparator.comparing(FileData::getName, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(FileData::getName));

            var projects = new LinkedHashMap<String, BranchProject>();
            for (FileData fileData : sortedFiles) {
                var externalPath = fileData.getName();
                var externalName = getExternalName(externalPath);
                var internalPath = branchRepository instanceof FolderMapper mapper
                        ? mapper.getRealPath(externalPath)
                        : externalPath;
                // Keyed by the folder the project lives in: that is what stays the same across branches,
                // while the name a branch shows it under does not.
                projects.putIfAbsent(internalPath,
                        new BranchProject(
                                externalName,
                                externalPath,
                                internalPath,
                                branch,
                                branchRepository,
                                fileData));
            }
            return new BranchSnapshot(branch, status, treeRevision, projects, null);
        }

        private List<WaiterCompletion> collectWaiterCompletions(Work work, BuildOutcome outcome) {
            var completions = new ArrayList<WaiterCompletion>();
            var iterator = waiters.iterator();
            while (iterator.hasNext()) {
                var waiter = iterator.next();
                if (waiter.invalidationSequence() > work.invalidationSequence()) {
                    continue;
                }
                if (outcome.failures().containsKey("")) {
                    completions.add(WaiterCompletion.failure(
                            waiter.future(),
                            new IOException(lastError(outcome.failures()))));
                    iterator.remove();
                } else if (waiter.branch() == null) {
                    if (outcome.failures().isEmpty() && outcome.retryBranches().isEmpty()) {
                        completions.add(WaiterCompletion.success(waiter.future(), snapshot.get()));
                        iterator.remove();
                    } else if (!outcome.failures().isEmpty()) {
                        completions.add(WaiterCompletion.failure(
                                waiter.future(),
                                new IOException(lastError(outcome.failures()))));
                        iterator.remove();
                    }
                } else if (outcome.succeededBranches().contains(waiter.branch())) {
                    completions.add(WaiterCompletion.success(waiter.future(), snapshot.get()));
                    iterator.remove();
                } else if (outcome.failures().containsKey(waiter.branch())) {
                    completions.add(WaiterCompletion.failure(
                            waiter.future(),
                            new IOException(outcome.failures().get(waiter.branch()))));
                    iterator.remove();
                }
            }
            return completions;
        }

        private void stop() {
            List<CompletableFuture<RepositorySnapshot>> pending;
            synchronized (monitor) {
                stopped = true;
                pending = waiters.stream().map(Waiter::future).toList();
                waiters.clear();
                dirtyBranches.clear();
                dirtyRepository = false;
            }
            var exception = new CancellationException("The branched project index is closed.");
            pending.forEach(future -> future.completeExceptionally(exception));
        }

        private void rejectIfStopped(CompletableFuture<RepositorySnapshot> future) {
            if (stopped || closed.get()) {
                future.completeExceptionally(new CancellationException("The branched project index is closed."));
            }
        }
    }

    private static String getExternalName(String externalPath) {
        var slash = externalPath.lastIndexOf('/');
        return slash < 0 ? externalPath : externalPath.substring(slash + 1);
    }

    /**
     * Derives a branch-scoped file record for a project already indexed on the default branch, keeping its external
     * identity while reporting the target branch and its tip revision and author.
     */
    private static FileData branchFileData(FileData source, String branch, BranchStatus status) {
        var copy = new FileData();
        copy.setName(source.getName());
        copy.setBranch(branch);
        copy.setVersion(status.lastCommitRevision());
        copy.setAuthor(status.lastCommitAuthor());
        copy.setComment(status.lastCommitMessage());
        copy.setModifiedAt(Date.from(status.lastCommitAt()));
        copy.setUniqueId(source.getUniqueId());
        source.getAdditionalData().values().forEach(copy::addAdditionalData);
        return copy;
    }

    private static String getRevisionPath(BranchRepository repository, String discoveryPath) {
        if (repository instanceof FolderMapper || discoveryPath.isEmpty()) {
            return "";
        }
        return discoveryPath.substring(0, discoveryPath.length() - 1);
    }

    private static Map<String, ProjectSnapshot> buildProjects(Collection<BranchSnapshot> branches,
                                                              String baseBranch) {
        var entriesByProject = new HashMap<String, Map<String, BranchProject>>();
        var branchSnapshots = new HashMap<String, BranchSnapshot>();
        for (BranchSnapshot branch : branches) {
            branchSnapshots.put(branch.branch(), branch);
            branch.projects().forEach((key, entry) -> entriesByProject
                    .computeIfAbsent(key, ignored -> new HashMap<>())
                    .put(branch.branch(), entry));
        }

        var built = new HashMap<String, ProjectSnapshot>();
        for (var entry : entriesByProject.entrySet()) {
            var entries = entry.getValue();
            var homeBranch = Branches.home(entries.keySet(),
                    baseBranch,
                    branch -> branchSnapshots.get(branch).status());
            var homeEntry = entries.get(homeBranch);
            var orderedEntries = new LinkedHashMap<String, BranchProject>();
            entries.keySet().stream().sorted(Branches.ORDER)
                    .forEach(branch -> orderedEntries.put(branch, entries.get(branch)));
            built.put(entry.getKey(), new ProjectSnapshot(homeEntry.externalName(), homeBranch, orderedEntries));
        }

        // Read in the order the projects are shown in, which the folder they live in does not give.
        var result = new LinkedHashMap<String, ProjectSnapshot>();
        built.entrySet()
                .stream()
                .sorted(Comparator.<Map.Entry<String, ProjectSnapshot>, String>comparing(e -> e.getValue().name(),
                        String.CASE_INSENSITIVE_ORDER).thenComparing(Map.Entry::getKey))
                .forEach(e -> result.put(e.getKey(), e.getValue()));
        return result;
    }

    /**
     * The given branch snapshots in repository listing order.
     */
    private static Map<String, BranchSnapshot> orderBranches(List<String> branchNames,
                                                             Map<String, BranchSnapshot> byBranch) {
        var ordered = new LinkedHashMap<String, BranchSnapshot>();
        branchNames.forEach(branch -> Optional.ofNullable(byBranch.get(branch))
                .ifPresent(value -> ordered.put(branch, value)));
        return ordered;
    }

    private static RepositorySnapshot withHealth(RepositorySnapshot snapshot, Map<String, String> failures) {
        var health = new IndexHealth(IndexState.DEGRADED, failedBranchNames(failures), lastError(failures));
        return new RepositorySnapshot(snapshot.repositoryId(),
                snapshot.branches(),
                snapshot.projects(),
                health,
                snapshot.published());
    }

    private static Set<String> failedBranchNames(Map<String, String> failures) {
        var names = new LinkedHashSet<String>();
        failures.keySet().stream().filter(name -> !name.isEmpty()).forEach(names::add);
        return names;
    }

    private static String lastError(Map<String, String> failures) {
        String last = null;
        for (String value : failures.values()) {
            last = value;
        }
        return Objects.requireNonNull(last);
    }

    private static <K, V> Map<K, V> immutableMap(Map<K, V> source) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(source));
    }

    private record Work(Set<String> branches, long invalidationSequence) {
    }

    private record Forks(Map<String, BranchSnapshot> branches, Set<String> stale) {
    }

    private record ScanState(RepositorySnapshot previous,
                             Map<String, BranchStatus> statuses,
                             Map<String, BranchTreeRevision> revisions,
                             Map<String, BranchSnapshot> nextBranches,
                             Map<String, String> failures,
                             Set<String> succeeded,
                             Set<String> retryBranches) {
    }

    private record Waiter(@Nullable String branch,
                          long invalidationSequence,
                          CompletableFuture<RepositorySnapshot> future) {
    }

    private record WaiterCompletion(CompletableFuture<RepositorySnapshot> future,
                                    @Nullable RepositorySnapshot snapshot,
                                    @Nullable Exception failure) {

        private static WaiterCompletion success(CompletableFuture<RepositorySnapshot> future,
                                                RepositorySnapshot snapshot) {
            return new WaiterCompletion(future, snapshot, null);
        }

        private static WaiterCompletion failure(CompletableFuture<RepositorySnapshot> future, Exception failure) {
            return new WaiterCompletion(future, null, failure);
        }

        private void complete() {
            if (failure == null) {
                future.complete(Objects.requireNonNull(snapshot));
            } else {
                future.completeExceptionally(failure);
            }
        }
    }

    private record BuildOutcome(RepositorySnapshot snapshot,
                                Set<String> succeededBranches,
                                Set<String> retryBranches,
                                Map<String, String> failures,
                                Set<String> staleForks) {
    }
}
