package org.openl.rules.workspace.dtr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Predicate;

import org.awaitility.Awaitility;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;

import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.BranchStatus;
import org.openl.rules.repository.api.BranchTreeRevision;
import org.openl.rules.repository.api.FeaturesBuilder;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.workspace.dtr.BranchedProjectIndexService.IndexState;
import org.openl.rules.workspace.dtr.BranchedProjectIndexService.RepositorySnapshot;

class BranchedProjectIndexServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-29T10:00:00Z");

    @Test
    void indexesProjectsAcrossBranchesAndChoosesBaseBranchAsHome() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-1", "tree-main", NOW, "DESIGN/Common");
        repository.put("feature/rates",
                "rates-1",
                "tree-rates",
                NOW.plusSeconds(60),
                "DESIGN/Common",
                "DESIGN/Rates");

        try (var service = new BranchedProjectIndexService()) {
            var snapshot = await(register(service, repository));

            assertEquals(IndexState.READY, snapshot.health().state());
            assertEquals(Set.of("main", "feature/rates"), snapshot.project("Common").orElseThrow().branches());
            assertEquals("main", snapshot.project("Common").orElseThrow().homeBranch());
            assertEquals("feature/rates", snapshot.project("Rates").orElseThrow().homeBranch());
            assertEquals("DESIGN/Rates",
                    snapshot.project("Rates").orElseThrow().homeEntry().internalPath());
            // "DESIGN" scopes the candidate tree revisions; one lookup maps the base projects across branches.
            assertEquals(Set.of("DESIGN"), repository.revisionPaths());
            assertEquals(List.of(Set.of("rates-1")), repository.presenceLookups());
            assertThrows(UnsupportedOperationException.class, snapshot.projects()::clear);
        }
    }

    @Test
    void tellsWhichProjectsTheDefaultBranchHeldWhereTheirBranchParted() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-2", "tree-main", NOW, "DESIGN/Common", "DESIGN/Archive/Claims");
        repository.put("release-2024.1", "release-1", "tree-release", NOW, "DESIGN/Common", "DESIGN/Claims");
        repository.partedAt("release-1", "main-1", "DESIGN/Common", "DESIGN/Claims");
        repository.put("feature-pricing", "pricing-1", "tree-pricing", NOW, "DESIGN/Common", "DESIGN/Pricing");
        repository.partedAt("pricing-1", "main-1", "DESIGN/Common", "DESIGN/Claims");
        repository.put("orphan", "orphan-1", "tree-orphan", NOW, "DESIGN/Orphan");

        try (var service = new BranchedProjectIndexService()) {
            var built = await(register(service, repository));
            assertNull(built.branches().get("release-2024.1").fork(),
                    "The build publishes before any history is walked: the forks follow in a pass of their own");

            var snapshot = awaitSnapshot(service, told -> told.branches().get("orphan").fork() != null);
            var release = snapshot.branches().get("release-2024.1");
            assertEquals(Boolean.TRUE, release.heldAtFork("DESIGN/Claims"),
                    "main had Claims when the release branch was created");
            assertNull(release.heldAtFork("DESIGN/Common"), "Only a project main does not hold now is told");
            assertEquals(Boolean.FALSE, snapshot.branches().get("feature-pricing").heldAtFork("DESIGN/Pricing"),
                    "main never had a project created in the branch");
            assertNull(snapshot.branches().get("orphan").heldAtFork("DESIGN/Orphan"),
                    "A branch that shares no history with main tells nothing about main");
            assertNull(snapshot.branches().get("main").fork(), "main holds every project of its own");
            // One fork point per branch holding a project main does not, one tree read of each fork point.
            assertEquals(List.of(Set.of("release-1", "pricing-1", "orphan-1")), repository.forkPointLookups());
            assertEquals(Set.of(Set.of("DESIGN/Claims"), Set.of("DESIGN/Pricing")),
                    Set.copyOf(repository.forkLookups()));

            await(service.invalidateRepository("design"));
            assertEquals(1, repository.forkPointLookups().size(),
                    "Unchanged tips keep every fork, the one of the branch without a fork point too");
        }
    }

    @Test
    void tellsTheForkAgainWhenTheDefaultBranchMoves() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-2", "tree-main", NOW, "DESIGN/Common");
        repository.put("release", "release-1", "tree-release", NOW, "DESIGN/Common", "DESIGN/Claims");
        repository.partedAt("release-1", "main-1", "DESIGN/Common", "DESIGN/Claims");

        try (var service = new BranchedProjectIndexService()) {
            await(register(service, repository));
            awaitSnapshot(service, told -> told.branches().get("release").fork() != null);

            // The release branch, merged into main, parts at its own tip, which holds Claims.
            repository.put("main", "main-3", "tree-main", NOW, "DESIGN/Common");
            repository.partedAt("release-1", "release-1", "DESIGN/Common", "DESIGN/Claims");
            var built = await(service.invalidateRepository("design"));
            assertEquals("main-2", built.branches().get("release").fork().baseTip(),
                    "The build carries the fork it had, so a write waiting for it waits for no history walk");

            var snapshot = awaitSnapshot(service,
                    told -> "main-3".equals(told.branches().get("release").fork().baseTip()));
            assertEquals(2, repository.forkPointLookups().size(), "A moved default branch tells the fork again");
            assertEquals(Boolean.TRUE, snapshot.branches().get("release").heldAtFork("DESIGN/Claims"));
            assertEquals(2, repository.forkLookups().size(), "A new fork point is read");
        }
    }

    @Test
    void tellsNoForkWhileItCannotBeReadAndReadsItAgainInALaterPass() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-2", "tree-main", NOW, "DESIGN/Common");
        repository.put("release", "release-1", "tree-release", NOW, "DESIGN/Claims");
        repository.partedAt("release-1", "main-1", "DESIGN/Claims");
        repository.failForkPointLookup(true);

        try (var service = new BranchedProjectIndexService()) {
            await(register(service, repository));
            var failed = awaitSnapshot(service, told -> told.branches().get("release").fork() != null);
            assertNull(failed.branches().get("release").heldAtFork("DESIGN/Claims"),
                    "A fork point that cannot be read tells nothing");
            await(service.invalidateRepository("design"));
            assertEquals(1, repository.forkPointLookups().size(), "It is not read again while neither tip moves");

            repository.failForkPointLookup(false);
            repository.failForkLookup(true);
            repository.put("main", "main-3", "tree-main-3", NOW, "DESIGN/Common");
            await(service.invalidateRepository("design"));
            var unread = awaitSnapshot(service,
                    told -> "main-3".equals(told.branches().get("release").fork().baseTip()));
            assertNull(unread.branches().get("release").heldAtFork("DESIGN/Claims"),
                    "A fork point whose tree cannot be read tells nothing");

            repository.failForkLookup(false);
            repository.put("main", "main-4", "tree-main-4", NOW, "DESIGN/Common");
            await(service.invalidateRepository("design"));
            var read = awaitSnapshot(service,
                    told -> Boolean.TRUE.equals(told.branches().get("release").heldAtFork("DESIGN/Claims")));
            assertEquals("main-4", read.branches().get("release").fork().baseTip());
            assertEquals(3, repository.forkPointLookups().size(), "A moved tip reads it again");
        }
    }

    @Test
    void readsAForkPointOnceWhileTheDefaultBranchMovesOnWithoutTheBranch() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-2", "tree-main", NOW, "DESIGN/Common");
        repository.put("release", "release-1", "tree-release", NOW, "DESIGN/Common", "DESIGN/Claims");
        repository.partedAt("release-1", "main-1", "DESIGN/Common", "DESIGN/Claims");

        try (var service = new BranchedProjectIndexService()) {
            await(register(service, repository));
            awaitSnapshot(service, told -> told.branches().get("release").fork() != null);
            repository.put("main", "main-3", "tree-main-3", NOW, "DESIGN/Common");
            await(service.invalidateRepository("design"));
            var moved = awaitSnapshot(service,
                    told -> "main-3".equals(told.branches().get("release").fork().baseTip()));

            assertEquals(2, repository.forkPointLookups().size(), "A moved default branch asks for the fork point");
            assertEquals(1, repository.forkLookups().size(), "The same fork point is not read again");
            assertEquals(Boolean.TRUE, moved.branches().get("release").heldAtFork("DESIGN/Claims"));

            // Rates, deleted from main, now counts too: the fork point is read again for it.
            repository.put("release", "release-2", "tree-release-2", NOW, "DESIGN/Claims", "DESIGN/Rates");
            repository.partedAt("release-2", "main-1", "DESIGN/Common", "DESIGN/Claims", "DESIGN/Rates");
            await(service.invalidateRepository("design"));
            var grown = awaitSnapshot(service,
                    told -> Boolean.TRUE.equals(told.branches().get("release").heldAtFork("DESIGN/Rates")));

            assertEquals(2, repository.forkLookups().size(), "A project not looked for at the fork point is read");
            assertEquals(Boolean.TRUE, grown.branches().get("release").heldAtFork("DESIGN/Claims"));
        }
    }

    @Test
    void letsAChangeInAfterTheBatchOfForksInHand() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-2", "tree-main", NOW, "DESIGN/Common");
        for (var i = 0; i < 150; i++) {
            var tip = "feature-%03d-1".formatted(i);
            repository.put("feature-%03d".formatted(i), tip, "tree-" + i, NOW, "DESIGN/Common", "DESIGN/New" + i);
            repository.partedAt(tip, "main-1", "DESIGN/Common");
        }

        try (var service = new BranchedProjectIndexService()) {
            var change = new AtomicReference<@Nullable CompletionStage<RepositorySnapshot>>();
            repository.beforeForkPointsReturn(() -> change.set(service.invalidateBranch("design", "main")));
            await(register(service, repository));
            poll(() -> change.get() != null);
            var built = await(Objects.requireNonNull(change.get()));

            assertEquals(100,
                    built.branches().values().stream().filter(branch -> branch.fork() != null).count(),
                    "The change stops the forks after the batch in hand, and its build carries the ones read");
            var snapshot = awaitSnapshot(service,
                    told -> told.branches().values().stream().allMatch(branch -> branch.fork() != null
                            || "main".equals(branch.branch())));
            assertEquals(List.of(100, 50), repository.forkPointLookups().stream().map(Set::size).toList(),
                    "The forks left are read after the build");
            assertEquals(Boolean.FALSE, snapshot.branches().get("feature-149").heldAtFork("DESIGN/New149"));
        }
    }

    @Test
    void readsTheOtherForksOfABatchWhenOneBranchCannotBeRead() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-2", "tree-main", NOW, "DESIGN/Common");
        repository.put("release", "release-1", "tree-release", NOW, "DESIGN/Claims");
        repository.partedAt("release-1", "main-1", "DESIGN/Claims");
        repository.put("broken", "broken-1", "tree-broken", NOW, "DESIGN/Broken");
        repository.partedAt("broken-1", "main-0");
        repository.failForkPointOf("broken-1");

        try (var service = new BranchedProjectIndexService()) {
            await(register(service, repository));
            var snapshot = awaitSnapshot(service, told -> told.branches().get("release").fork() != null);

            assertEquals(Boolean.TRUE, snapshot.branches().get("release").heldAtFork("DESIGN/Claims"),
                    "A branch whose history cannot be read keeps no other branch of the batch from its fork");
            assertNull(snapshot.branches().get("broken").heldAtFork("DESIGN/Broken"),
                    "The branch that cannot be read tells nothing");
            assertEquals(Set.of(Set.of("release-1", "broken-1"), Set.of("broken-1"), Set.of("release-1")),
                    Set.copyOf(repository.forkPointLookups()),
                    "The batch is asked together, then each of its branches alone");
        }
    }

    @Test
    void tellsNothingOfAForkThatCannotBeReadAgain() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-2", "tree-main", NOW, "DESIGN/Common");
        repository.put("release", "release-1", "tree-release", NOW, "DESIGN/Common", "DESIGN/Claims");
        repository.partedAt("release-1", "main-1", "DESIGN/Common", "DESIGN/Claims");

        try (var service = new BranchedProjectIndexService()) {
            await(register(service, repository));
            awaitSnapshot(service, told -> told.branches().get("release").fork() != null);
            repository.put("main", "main-3", "tree-main-3", NOW, "DESIGN/Common");
            repository.failForkPointLookup(true);
            await(service.invalidateRepository("design"));
            var snapshot = awaitSnapshot(service,
                    told -> "main-3".equals(told.branches().get("release").fork().baseTip()));

            assertNull(snapshot.branches().get("release").heldAtFork("DESIGN/Claims"),
                    """
                    The fork told for an earlier default branch tip may tell of a fork point the branch no longer \
                    parts at, so it is not kept""");
        }
    }

    @Test
    void readsNoForkWhenTheDefaultBranchHoldsEveryProject() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-1", "tree-main", NOW, "DESIGN/Common", "DESIGN/Rates");
        repository.put("feature", "feature-1", "tree-feature", NOW, "DESIGN/Common");

        try (var service = new BranchedProjectIndexService()) {
            var snapshot = await(register(service, repository));
            // The next build waits for the fork pass after the first one, so a lookup that pass made would be seen.
            await(service.invalidateRepository("design"));

            assertNull(snapshot.branches().get("feature").fork());
            assertEquals(List.of(), repository.forkPointLookups());
        }
    }

    @Test
    void tellsNoForkWithoutTheDefaultBranch() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("feature", "feature-1", "tree-feature", NOW, "DESIGN/Rates");

        try (var service = new BranchedProjectIndexService()) {
            var snapshot = await(register(service, repository));
            // The next build waits for the fork pass after the first one, so a lookup that pass made would be seen.
            await(service.invalidateRepository("design"));

            assertNull(snapshot.branches().get("feature").fork());
            assertEquals(List.of(), repository.forkPointLookups());
        }
    }

    @Test
    void scansOnAPlatformThreadToLeaveTheCarriersOfVirtualThreadsFree() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-1", "tree-main", NOW, "DESIGN/Common");
        var scanThreadVirtual = new AtomicReference<@Nullable Boolean>();
        when(repository.repository.listBranches()).thenAnswer(invocation -> {
            scanThreadVirtual.set(Thread.currentThread().isVirtual());
            return List.of("main");
        });

        try (var service = new BranchedProjectIndexService()) {
            await(register(service, repository));

            assertEquals(Boolean.FALSE, scanThreadVirtual.get());
        }
    }

    @Test
    void representsAProjectMissingFromTheBaseBranchByAProtectedBranch() throws Exception {
        var repository = new TestBranchRepository();
        repository.protect("release-2024.1");
        repository.put("main", "main-1", "tree-main", NOW, "DESIGN/Common");
        repository.put("release-2024.1", "release-1", "tree-release", NOW, "DESIGN/Common", "DESIGN/Rates");
        repository.put("EPBDS-12345-fix", "fix-1", "tree-fix", NOW.plusSeconds(60), "DESIGN/Rates");

        try (var service = new BranchedProjectIndexService()) {
            var snapshot = await(register(service, repository));

            assertEquals("main", snapshot.project("Common").orElseThrow().homeBranch());
            assertEquals("release-2024.1", snapshot.project("Rates").orElseThrow().homeBranch(),
                    "A protected branch must outrank a ticket branch that was pushed to later.");
            assertEquals(Set.of("release-2024.1", "EPBDS-12345-fix"),
                    snapshot.project("Rates").orElseThrow().branches(),
                    "Ranking must not change which branches hold the project.");
        }
    }

    @Test
    void mapsDefaultBranchProjectsAcrossBranchesBeforeDiscoveringTheRest() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-1", "tree-main", NOW, "DESIGN/Common");
        repository.put("feature", "feature-1", "tree-feature", NOW, "DESIGN/Common", "DESIGN/Rates");
        var releaseScan = pauseScans(repository, "feature");

        try (var service = new BranchedProjectIndexService()) {
            var build = register(service, repository);

            // The default branch is indexed and its projects mapped across their branches before the rest is scanned.
            var early = awaitEarlySnapshot(service, releaseScan);
            assertEquals(Set.of("main", "feature"), early.project("Common").orElseThrow().branches());
            assertTrue(early.project("Rates").isEmpty(), "A non-default-branch project is discovered only later.");

            releaseScan.release().countDown();
            var complete = await(build);
            assertEquals(IndexState.READY, complete.health().state());
            assertEquals(Set.of("feature"), complete.project("Rates").orElseThrow().branches());
        }
    }

    @Test
    void readsEachSharedTipOnceAndSkipsBranchesThatNeedNoRead() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-1", "tree-main", NOW, "DESIGN/Common", "DESIGN/Shared");
        repository.put("copy", "copy-1", "tree-main", NOW, "DESIGN/Common", "DESIGN/Shared");
        repository.put("feature", "feature-1", "tree-feature", NOW, "DESIGN/Common");
        repository.put("twin", "feature-1", "tree-feature", NOW, "DESIGN/Common");
        repository.put("other", "other-1", "tree-other", NOW, "DESIGN/Rates");
        repository.put("empty", "empty-1", null, NOW);
        var releaseScan = pauseScans(repository, "copy", "empty", "feature", "other", "twin");

        try (var service = new BranchedProjectIndexService()) {
            var build = register(service, repository);

            var early = awaitEarlySnapshot(service, releaseScan);
            assertEquals(Set.of("main", "copy", "feature", "twin"),
                    early.project("Common").orElseThrow().branches());
            assertEquals(Set.of("main", "copy"), early.project("Shared").orElseThrow().branches());
            // "copy" has the tree of the default branch and "empty" has no discovery folder: neither is read.
            // "feature" and "twin" share a tip, which is read once.
            assertEquals(List.of(Set.of("feature-1", "other-1")), repository.presenceLookups());

            releaseScan.release().countDown();
            assertEquals(IndexState.READY, await(build).health().state());
        }
    }

    @Test
    void keepsDefaultBranchProjectsOnTheDefaultBranchUntilScanWhenTheLookupFails() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-1", "tree-main", NOW, "DESIGN/Common");
        repository.put("feature", "feature-1", "tree-feature", NOW, "DESIGN/Common");
        repository.failPresenceLookup();
        var releaseScan = pauseScans(repository, "feature");

        try (var service = new BranchedProjectIndexService()) {
            var build = register(service, repository);

            var early = awaitEarlySnapshot(service, releaseScan);
            assertEquals(Set.of("main"), early.project("Common").orElseThrow().branches());

            releaseScan.release().countDown();
            var complete = await(build);
            assertEquals(IndexState.READY, complete.health().state());
            assertEquals(Set.of("main", "feature"), complete.project("Common").orElseThrow().branches());
        }
    }

    /** Holds the scan of the first of the given branches that is scanned, until the returned latch is released. */
    private static ScanPause pauseScans(TestBranchRepository repository, String... branches) {
        var pause = new ScanPause(new CountDownLatch(1), new CountDownLatch(1));
        for (var branch : branches) {
            repository.beforeScanReturns(branch, () -> {
                pause.reached().countDown();
                try {
                    assertTrue(pause.release().await(5, TimeUnit.SECONDS));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }
        return pause;
    }

    private static RepositorySnapshot awaitEarlySnapshot(BranchedProjectIndexService service,
                                                         ScanPause pause) throws InterruptedException {
        assertTrue(pause.reached().await(5, TimeUnit.SECONDS));
        var early = service.getSnapshot("design");
        assertEquals(IndexState.INDEXING, early.health().state());
        return early;
    }

    private record ScanPause(CountDownLatch reached, CountDownLatch release) {
    }

    @Test
    void abandonsThePassWhenTheThreadCarryingItIsInterrupted() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-1", "tree-main", NOW, "DESIGN/Common");
        repository.put("feature", "feature-1", "tree-feature", NOW, "DESIGN/Rates");
        // The hook runs on the thread that carries the scan, so it can interrupt the pass part-way through.
        repository.beforeScanReturns("main", () -> Thread.currentThread().interrupt());

        try (var service = new BranchedProjectIndexService()) {
            var build = register(service, repository);

            assertThrows(TimeoutException.class, () -> build.toCompletableFuture().get(1, TimeUnit.SECONDS));
            assertEquals(0, repository.scanCount("feature"), "An abandoned pass must not scan further branches.");
            assertFalse(service.getSnapshot("design").published(),
                    "A pass that stopped part-way describes less than the repository holds.");
        }
    }

    @Test
    void reportsAsChangedOnlyWhatTheRepositoryDidNotHoldBefore() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-1", "tree-main", NOW, "DESIGN/Common");
        var reads = new AtomicInteger();

        try (var service = new BranchedProjectIndexService()) {
            await(service.register(repository.repository(), "DESIGN/", changed -> {
                if (changed) {
                    reads.incrementAndGet();
                }
            }));
            // The first build reports a change; how often is its own business (it publishes an early
            // snapshot of the base branch before the slower discovery of the rest).
            var afterFirstBuild = reads.get();
            assertTrue(afterFirstBuild >= 1, "The first snapshot holds what the reader had not seen.");

            // Anything the repository reports rebuilds the index, including work that leaves its content
            // alone. A reader that turns a change into a ping every session answers by re-reading the
            // whole workspace, so republishing the same content must not read as a change.
            await(service.invalidateRepository("design"));
            assertEquals(afterFirstBuild, reads.get(), "A republished snapshot is not a change.");

            repository.put("main", "main-2", "tree-main-2", NOW.plusSeconds(60), "DESIGN/Common", "DESIGN/Rates");
            await(service.invalidateRepository("design"));

            assertEquals(afterFirstBuild + 1, reads.get(), "A snapshot holding a new project is a change.");
        }
    }

    @Test
    void keepsIndexingWhenTheReaderOfAPublishedSnapshotFails() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-1", "tree-main", NOW, "DESIGN/Common");
        var reads = new AtomicInteger();

        try (var service = new BranchedProjectIndexService()) {
            await(service.register(repository.repository(), "DESIGN/", changed -> {
                reads.incrementAndGet();
                throw new IllegalStateException("The reader cannot take the snapshot.");
            }));
            repository.put("main", "main-2", "tree-main-2", NOW.plusSeconds(60), "DESIGN/Common", "DESIGN/Rates");

            // A reader that fails must not stop the repository from being indexed.
            var refreshed = await(service.invalidateRepository("design"));

            assertTrue(refreshed.project("Rates").isPresent());
            assertTrue(reads.get() >= 2, "Every published snapshot must still be offered to the reader.");
        }
    }

    @Test
    void choosesTheActualBaseRefWhenItsConfiguredCasingDiffers() throws Exception {
        var repository = new TestBranchRepository();
        repository.baseBranch("MAIN");
        repository.put("main", "main-1", "tree-main", NOW, "DESIGN/Common");
        repository.put("feature/rates",
                "rates-1",
                "tree-rates",
                NOW.plusSeconds(60),
                "DESIGN/Common");

        try (var service = new BranchedProjectIndexService()) {
            var snapshot = await(register(service, repository));

            assertEquals("main", snapshot.project("Common").orElseThrow().homeBranch());
        }
    }

    @Test
    void choosesNewestNonBaseBranchAndUsesNameAsTieBreaker() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-1", "tree-main", NOW);
        repository.put("feature/B", "b-1", "tree-b", NOW.plusSeconds(60), "DESIGN/Rates");
        repository.put("feature/a", "a-1", "tree-a", NOW.plusSeconds(60), "DESIGN/Rates");

        try (var service = new BranchedProjectIndexService()) {
            var snapshot = await(register(service, repository));

            assertEquals("feature/a", snapshot.project("rates").orElseThrow().homeBranch());
        }
    }

    @Test
    void usesPhysicalRootRevisionForMappedRepositories() throws Exception {
        var repository = new TestBranchRepository(true);
        repository.put("main", "main-1", "tree-main", NOW, "DESIGN/Project");

        try (var service = new BranchedProjectIndexService()) {
            await(register(service, repository));

            assertEquals(Set.of(""), repository.revisionPaths());
        }
    }

    @Test
    void preservesPathQualifiedExternalProjectIdentity() throws Exception {
        var repository = new TestBranchRepository();
        var one = "Rates:" + "1".repeat(64);
        var two = "Rates:" + "2".repeat(64);
        repository.put("main", "main-1", "tree-main", NOW, "DESIGN/" + one, "DESIGN/" + two, "DESIGN/Notes:draft");
        repository.put("feature", "feature-1", "tree-feature", NOW, "DESIGN/" + one);

        try (var service = new BranchedProjectIndexService()) {
            var snapshot = await(register(service, repository));

            assertEquals(Set.of("main", "feature"), snapshot.project(one).orElseThrow().branches());
            assertEquals(Set.of("main"), snapshot.project(two).orElseThrow().branches());
            // A colon that ends in no folder hash belongs to the name, and is matched as part of it.
            assertEquals(Set.of("main"), snapshot.project("Notes:draft").orElseThrow().branches());
            assertEquals(3, snapshot.projects().size());
        }
    }

    @Test
    void reusesUnchangedBranchesAndRemovesDeletedRefs() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-1", "tree-main", NOW, "DESIGN/Main");
        repository.put("feature", "feature-1", "tree-feature", NOW, "DESIGN/Feature");

        try (var service = new BranchedProjectIndexService()) {
            await(register(service, repository));
            assertEquals(1, repository.scanCount("main"));
            assertEquals(1, repository.scanCount("feature"));

            await(service.invalidateRepository("design"));
            assertEquals(1, repository.scanCount("main"));
            assertEquals(1, repository.scanCount("feature"));

            repository.remove("feature");
            var snapshot = await(service.invalidateRepository("design"));
            assertFalse(snapshot.branches().containsKey("feature"));
            assertTrue(snapshot.project("Feature").isEmpty());
        }
    }

    @Test
    void refreshesProjectMetadataWhenMergeTipPreservesTree() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-1", "tree-main", NOW);
        repository.put("feature", "feature-1", "tree-feature", NOW, "DESIGN/Feature");

        try (var service = new BranchedProjectIndexService()) {
            var initial = await(register(service, repository));
            assertEquals("feature-1",
                    initial.project("Feature").orElseThrow().entry("feature").orElseThrow().fileData().getVersion());

            repository.put("feature",
                    "feature-2",
                    "tree-feature",
                    true,
                    NOW.plusSeconds(60),
                    "DESIGN/Feature");
            var refreshed = await(service.invalidateRepository("design"));

            assertEquals(2, repository.scanCount("feature"));
            assertEquals("feature-2",
                    refreshed.project("Feature")
                            .orElseThrow()
                            .entry("feature")
                            .orElseThrow()
                            .fileData()
                            .getVersion());
        }
    }

    @Test
    void retainsLastKnownGoodBranchAfterScanFailure() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-1", "tree-main", NOW);
        repository.put("feature", "feature-1", "tree-1", NOW, "DESIGN/Old");

        try (var service = new BranchedProjectIndexService()) {
            await(register(service, repository));
            repository.put("feature", "feature-2", "tree-2", NOW.plusSeconds(60), "DESIGN/New");
            repository.failScan("feature");

            assertThrows(ExecutionException.class, () -> await(service.invalidateBranch("design", "feature")));
            var degraded = service.getSnapshot("design");
            assertEquals(IndexState.DEGRADED, degraded.health().state());
            assertEquals(Set.of("feature"), degraded.health().failedBranches());
            assertEquals("Branch content cannot be indexed.", degraded.health().lastError());
            assertTrue(degraded.project("Old").isPresent());
            assertTrue(degraded.project("New").isEmpty());

            repository.allowScan("feature");
            var recovered = await(service.invalidateBranch("design", "feature"));
            assertEquals(IndexState.READY, recovered.health().state());
            assertTrue(recovered.project("Old").isEmpty());
            assertTrue(recovered.project("New").isPresent());
        }
    }

    @Test
    void retainsBranchForMissingStatusAndRevisionUntilRecovery() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-1", "tree-main", NOW);
        repository.put("feature", "feature-1", "tree-1", NOW, "DESIGN/Old");

        try (var service = new BranchedProjectIndexService()) {
            await(register(service, repository));
            repository.put("feature", "feature-2", "tree-2", NOW.plusSeconds(60), "DESIGN/New");

            repository.omitStatus("feature");
            assertThrows(ExecutionException.class, () -> await(service.invalidateRepository("design")));
            assertTrue(service.getSnapshot("design").project("Old").isPresent());

            repository.includeStatus("feature");
            repository.omitRevision("feature");
            assertThrows(ExecutionException.class, () -> await(service.invalidateRepository("design")));
            assertTrue(service.getSnapshot("design").project("Old").isPresent());

            repository.includeRevision("feature");
            var recovered = await(service.invalidateRepository("design"));
            assertTrue(recovered.project("Old").isEmpty());
            assertTrue(recovered.project("New").isPresent());
        }
    }

    @Test
    void recoversFromRepositoryEnumerationFailureWithoutExposingProviderMessage() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-1", "tree-main", NOW, "DESIGN/Project");
        repository.failBranchListing();

        try (var service = new BranchedProjectIndexService()) {
            assertThrows(ExecutionException.class, () -> await(register(service, repository)));
            var degraded = service.getSnapshot("design");
            assertEquals(IndexState.DEGRADED, degraded.health().state());
            assertEquals("Repository branches cannot be indexed.", degraded.health().lastError());

            repository.allowBranchListing();
            assertEquals(IndexState.READY, await(service.invalidateRepository("design")).health().state());

            repository.failBranchListing();
            assertThrows(ExecutionException.class, () -> await(service.invalidateBranch("design", "main")));
        }
    }

    @Test
    void retriesWhenBranchTipChangesDuringScan() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-1", "tree-main", NOW);
        repository.put("feature", "feature-1", "tree-1", NOW, "DESIGN/Old");

        try (var service = new BranchedProjectIndexService()) {
            await(register(service, repository));
            repository.put("feature", "feature-2", "tree-2", NOW.plusSeconds(60), "DESIGN/Old");
            repository.beforeScanReturns("feature",
                    () -> repository.put(
                            "feature",
                            "feature-3",
                            "tree-3",
                            NOW.plusSeconds(120),
                            "DESIGN/Old",
                            "DESIGN/New"));

            var snapshot = await(service.invalidateBranch("design", "feature"));

            assertTrue(snapshot.project("New").isPresent());
            assertEquals("feature-3",
                    Objects.requireNonNull(snapshot.branches().get("feature")).status().lastCommitRevision());
            assertEquals(3, repository.scanCount("feature"));
        }
    }

    /** A change told while the indexing pass ends is indexed, whenever it comes. */
    @Test
    void indexesAChangeToldWhileThePassEnds() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-1", "tree-main", NOW);
        repository.put("feature", "feature-1", "tree-1", NOW, "DESIGN/Project");

        try (var service = new BranchedProjectIndexService()) {
            await(register(service, repository));
            try (var tellers = Executors.newFixedThreadPool(4)) {
                var told = new ArrayList<Future<Integer>>();
                for (var teller = 0; teller < 4; teller++) {
                    told.add(tellers.submit(() -> {
                        var indexed = 0;
                        for (var i = 0; i < 5_000; i++) {
                            // A change told as a pass ends is indexed by a pass of its own, not left waiting
                            if (service.invalidateBranch("design", "feature")
                                    .toCompletableFuture()
                                    .get(5, TimeUnit.SECONDS) != null) {
                                indexed++;
                            }
                        }
                        return indexed;
                    }));
                }
                for (var future : told) {
                    assertEquals(5_000, future.get());
                }
            }
        }
    }

    @Test
    void coalescesInvalidationThatArrivesDuringBuild() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-1", "tree-main", NOW);
        repository.put("feature", "feature-1", "tree-1", NOW, "DESIGN/Project");

        try (var service = new BranchedProjectIndexService()) {
            await(register(service, repository));
            repository.put("feature", "feature-2", "tree-2", NOW.plusSeconds(60), "DESIGN/Project");
            var followUp = new AtomicReference<CompletionStage<BranchedProjectIndexService.RepositorySnapshot>>();
            repository.beforeScanReturns("feature", () -> {
                followUp.set(service.invalidateBranch("design", "feature"));
                repository.blockNextBranchListing();
            });

            await(service.invalidateBranch("design", "feature"));
            assertTrue(repository.awaitBlockedBranchListing());
            assertFalse(Objects.requireNonNull(followUp.get()).toCompletableFuture().isDone(),
                    "An invalidation must not be satisfied by a build that started before it arrived.");
            repository.releaseBranchListing();
            await(Objects.requireNonNull(followUp.get()));

            assertTrue(repository.statusReadCount() >= 3);
            assertEquals(2, repository.scanCount("feature"),
                    "The follow-up pass must reuse the tree that the preceding pass already indexed.");
        }
    }

    @Test
    void completesRefreshWithoutHoldingCoordinatorLock() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-1", "tree-main", NOW, "DESIGN/Project");
        var pause = pauseScans(repository, "main");

        try (var service = new BranchedProjectIndexService()) {
            var refresh = register(service, repository);
            assertTrue(pause.reached().await(5, TimeUnit.SECONDS));
            var callback = refresh.thenRun(() -> {
                try {
                    CompletableFuture.runAsync(() -> service.invalidateBranch("design", "main"))
                            .get(1, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new IllegalStateException("A completion callback could not reacquire the coordinator.", e);
                }
            });
            pause.release().countDown();

            await(callback.thenApply(ignored -> service.getSnapshot("design")));
        }
    }

    @Test
    void closeCancelsInFlightBuildAndPreventsPublication() throws Exception {
        var repository = new TestBranchRepository();
        repository.put("main", "main-1", "tree-main", NOW, "DESIGN/Project");
        var pause = pauseScans(repository, "main");
        var service = new BranchedProjectIndexService();

        var initialBuild = register(service, repository);
        assertTrue(pause.reached().await(5, TimeUnit.SECONDS));
        assertEquals(IndexState.INDEXING, service.getSnapshot("design").health().state());
        service.close();
        pause.release().countDown();

        assertThrows(CancellationException.class, () -> await(initialBuild));
        assertThrows(IllegalStateException.class, () -> service.getSnapshot("design"));
    }

    /**
     * Registers the repository under test. These tests read the published snapshot themselves, so they do not
     * observe the publish callback.
     */
    private static CompletionStage<BranchedProjectIndexService.RepositorySnapshot> register(
            BranchedProjectIndexService service, TestBranchRepository repository) {
        return service.register(repository.repository(), "DESIGN/", changed -> {
        });
    }

    private static BranchedProjectIndexService.RepositorySnapshot await(
            CompletionStage<BranchedProjectIndexService.RepositorySnapshot> stage) throws Exception {
        return stage.toCompletableFuture().get(5, TimeUnit.SECONDS);
    }

    /** The published snapshot once it meets the condition, as the fork pass after a build publishes it. */
    private static RepositorySnapshot awaitSnapshot(BranchedProjectIndexService service,
                                                    Predicate<RepositorySnapshot> condition) {
        poll(() -> condition.test(service.getSnapshot("design")));
        return service.getSnapshot("design");
    }

    /** Waits until the condition holds. */
    private static void poll(Callable<Boolean> condition) {
        Awaitility.waitAtMost(Duration.ofSeconds(5)).until(condition);
    }

    private static final class TestBranchRepository {
        private final BranchRepository repository;
        private final Map<String, BranchData> branches = new LinkedHashMap<>();
        private final Map<String, BranchRepository> views = new LinkedHashMap<>();
        private final Map<String, AtomicInteger> scanCounts = new LinkedHashMap<>();
        private final Map<String, Runnable> beforeScanReturns = new LinkedHashMap<>();
        private final Set<String> failingScans = new HashSet<>();
        private final Set<String> omittedStatuses = new HashSet<>();
        private final Set<String> protectedBranches = new HashSet<>();
        private final Set<String> omittedRevisions = new HashSet<>();
        private final Set<String> revisionPaths = new HashSet<>();
        private final List<Set<String>> presenceLookups = new CopyOnWriteArrayList<>();
        private final Map<String, String> forkPoints = new ConcurrentHashMap<>();
        private final Map<String, List<String>> commits = new ConcurrentHashMap<>();
        private final List<Set<String>> forkPointLookups = new CopyOnWriteArrayList<>();
        private final List<Set<String>> forkLookups = new CopyOnWriteArrayList<>();
        private final AtomicReference<@Nullable Runnable> beforeForkPointsReturn = new AtomicReference<>();
        private final Set<String> unreadableTips = ConcurrentHashMap.newKeySet();
        private volatile boolean forkPointLookupFails;
        private volatile boolean forkLookupFails;
        private volatile boolean presenceLookupFails;
        private final AtomicInteger statusReads = new AtomicInteger();
        private volatile @Nullable CountDownLatch blockedListingStarted;
        private volatile @Nullable CountDownLatch blockedListingRelease;
        private volatile boolean blockListing;
        private boolean branchListingFails;

        private TestBranchRepository() throws IOException {
            this(false);
        }

        private TestBranchRepository(boolean mapped) throws IOException {
            repository = mapped
                    ? mock(BranchRepository.class, withSettings().extraInterfaces(FolderMapper.class))
                    : mock(BranchRepository.class);
            when(repository.getId()).thenReturn("design");
            when(repository.getName()).thenReturn("Design repository");
            when(repository.getBranch()).thenReturn("main");
            when(repository.getBaseBranch()).thenReturn("main");
            when(repository.supports())
                    .thenReturn(new FeaturesBuilder(repository).setFolders(true).setBranches(true).build());
            when(repository.listBranches()).thenAnswer(invocation -> {
                if (branchListingFails) {
                    throw new IOException("Sensitive branch provider endpoint");
                }
                var started = blockedListingStarted;
                var release = blockedListingRelease;
                if (blockListing && started != null && release != null) {
                    blockListing = false;
                    started.countDown();
                    if (!release.await(5, TimeUnit.SECONDS)) {
                        throw new IOException("Timed out waiting to release branch listing.");
                    }
                }
                return branches.keySet()
                        .stream()
                        .sorted(Branches.ORDER)
                        .toList();
            });
            when(repository.getBranchStatuses(anyCollection())).thenAnswer(invocation -> {
                statusReads.incrementAndGet();
                Collection<String> requested = invocation.getArgument(0);
                var result = new LinkedHashMap<String, BranchStatus>();
                requested.forEach(branch -> {
                    var data = branches.get(branch);
                    if (data != null && !omittedStatuses.contains(branch)) {
                        result.put(branch, withProtection(branch, data.status()));
                    }
                });
                return result;
            });
            when(repository.getBranchTreeRevisions(anyCollection(), anyString())).thenAnswer(invocation -> {
                Collection<String> requested = invocation.getArgument(0);
                String path = invocation.getArgument(1);
                revisionPaths.add(path);
                var result = new LinkedHashMap<String, BranchTreeRevision>();
                requested.forEach(branch -> {
                    var data = branches.get(branch);
                    if (data != null && !omittedRevisions.contains(branch)) {
                        result.put(branch,
                                new BranchTreeRevision(data.status().lastCommitRevision(),
                                        data.treeRevision(),
                                        data.tipAffectsPath()));
                    }
                });
                return result;
            });
            when(repository.getPresentPaths(anyCollection(), anyCollection())).thenAnswer(invocation -> {
                Collection<String> requested = invocation.getArgument(0);
                Collection<String> paths = invocation.getArgument(1);
                var fails = presenceLookupFails;
                presenceLookups.add(Set.copyOf(requested));
                if (fails) {
                    throw new IOException("Sensitive test repository URI");
                }
                return presentPaths(requested, paths, tip -> branches.values()
                        .stream()
                        .filter(data -> data.status().lastCommitRevision().equals(tip))
                        .findFirst()
                        .map(BranchData::projects)
                        .orElse(null));
            });
            when(repository.getForkPoints(anyCollection(), anyString())).thenAnswer(invocation -> {
                Collection<String> requested = invocation.getArgument(0);
                var fails = forkPointLookupFails || requested.stream().anyMatch(unreadableTips::contains);
                forkPointLookups.add(Set.copyOf(requested));
                Optional.ofNullable(beforeForkPointsReturn.getAndSet(null)).ifPresent(Runnable::run);
                if (fails) {
                    throw new IOException("Sensitive test repository URI");
                }
                var result = new LinkedHashMap<String, String>();
                requested.forEach(tip -> Optional.ofNullable(forkPoints.get(tip))
                        .ifPresent(forkPoint -> result.put(tip, forkPoint)));
                return result;
            });
            when(repository.forBranch(anyString())).thenAnswer(invocation -> views.get(invocation.getArgument(0)));
        }

        /** Makes the branch tip part from the default branch at a commit that holds the given projects. */
        private void partedAt(String tip, String forkPoint, String... projects) {
            forkPoints.put(tip, forkPoint);
            commits.put(forkPoint, List.of(projects));
        }

        /** Runs the action once, while the next fork points are looked up. */
        private void beforeForkPointsReturn(Runnable action) {
            beforeForkPointsReturn.set(action);
        }

        /** Makes every lookup that asks for the fork point of the tip fail, as a history that cannot be read does. */
        private void failForkPointOf(String tip) {
            unreadableTips.add(tip);
        }

        private void failForkPointLookup(boolean fails) {
            forkPointLookupFails = fails;
        }

        private void failForkLookup(boolean fails) {
            forkLookupFails = fails;
        }

        private List<Set<String>> forkPointLookups() {
            return List.copyOf(forkPointLookups);
        }

        private List<Set<String>> forkLookups() {
            return List.copyOf(forkLookups);
        }

        private BranchRepository repository() {
            return repository;
        }

        private void baseBranch(String branch) {
            when(repository.getBaseBranch()).thenReturn(branch);
        }

        private synchronized void put(String branch,
                                      String revision,
                                      @Nullable String treeRevision,
                                      Instant committedAt,
                                      String... projects) {
            var previous = branches.get(branch);
            var tipAffectsPath = previous == null || !Objects.equals(previous.treeRevision(), treeRevision);
            put(branch, revision, treeRevision, tipAffectsPath, committedAt, projects);
        }

        private synchronized void put(String branch,
                                      String revision,
                                      @Nullable String treeRevision,
                                      boolean tipAffectsPath,
                                      Instant committedAt,
                                      String... projects) {
            branches.put(branch,
                    new BranchData(
                            new BranchStatus(new UserInfo("author"), committedAt, "Change", revision, false),
                            treeRevision,
                            tipAffectsPath,
                            List.of(projects)));
            views.computeIfAbsent(branch, this::createView);
            scanCounts.computeIfAbsent(branch, ignored -> new AtomicInteger());
        }

        private synchronized void remove(String branch) {
            branches.remove(branch);
        }

        private synchronized void protect(String branch) {
            protectedBranches.add(branch);
        }

        /**
         * Marks the status as a real repository does: protection comes from the configuration, not from the tip.
         */
        private synchronized BranchStatus withProtection(String branch, BranchStatus status) {
            return new BranchStatus(status.lastCommitAuthor(),
                    status.lastCommitAt(),
                    status.lastCommitMessage(),
                    status.lastCommitRevision(),
                    protectedBranches.contains(branch));
        }

        private synchronized void failScan(String branch) {
            failingScans.add(branch);
        }

        private synchronized void allowScan(String branch) {
            failingScans.remove(branch);
        }

        private synchronized void omitStatus(String branch) {
            omittedStatuses.add(branch);
        }

        private synchronized void includeStatus(String branch) {
            omittedStatuses.remove(branch);
        }

        private synchronized void omitRevision(String branch) {
            omittedRevisions.add(branch);
        }

        private synchronized void includeRevision(String branch) {
            omittedRevisions.remove(branch);
        }

        private void failPresenceLookup() {
            presenceLookupFails = true;
        }

        private List<Set<String>> presenceLookups() {
            return List.copyOf(presenceLookups);
        }

        private synchronized void failBranchListing() {
            branchListingFails = true;
        }

        private synchronized void allowBranchListing() {
            branchListingFails = false;
        }

        private synchronized void beforeScanReturns(String branch, Runnable action) {
            beforeScanReturns.put(branch, action);
        }

        private void blockNextBranchListing() {
            blockedListingStarted = new CountDownLatch(1);
            blockedListingRelease = new CountDownLatch(1);
            blockListing = true;
        }

        private boolean awaitBlockedBranchListing() throws InterruptedException {
            return Objects.requireNonNull(blockedListingStarted).await(5, TimeUnit.SECONDS);
        }

        private void releaseBranchListing() {
            Objects.requireNonNull(blockedListingRelease).countDown();
        }

        private int scanCount(String branch) {
            return Objects.requireNonNull(scanCounts.get(branch)).get();
        }

        private int statusReadCount() {
            return statusReads.get();
        }

        private Set<String> revisionPaths() {
            return Set.copyOf(revisionPaths);
        }

        private BranchRepository createView(String branch) {
            var view = mock(BranchRepository.class);
            when(view.supports()).thenReturn(new FeaturesBuilder(view).setFolders(true).setBranches(true).build());
            try {
                when(view.listFolders(anyString())).thenAnswer(invocation -> scan(branch));
                when(view.getPresentPaths(anyCollection(), anyCollection())).thenAnswer(this::presentAtFork);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            return view;
        }

        /** The projects a fork point holds, as a branch view tells them. */
        private Map<String, Set<String>> presentAtFork(InvocationOnMock invocation) throws IOException {
            Collection<String> requested = invocation.getArgument(0);
            Collection<String> paths = invocation.getArgument(1);
            var fails = forkLookupFails;
            forkLookups.add(Set.copyOf(paths));
            if (fails) {
                throw new IOException("Sensitive test repository URI");
            }
            return presentPaths(requested, paths, commits::get);
        }

        /** The given paths each commit holds, a commit the repository does not know left out. */
        private static Map<String, Set<String>> presentPaths(Collection<String> commits,
                                                             Collection<String> paths,
                                                             Function<String, @Nullable List<String>> projectsOf) {
            var result = new LinkedHashMap<String, Set<String>>();
            commits.forEach(commit -> Optional.ofNullable(projectsOf.apply(commit))
                    .ifPresent(held -> result.put(commit, Set.copyOf(paths.stream().filter(held::contains).toList()))));
            return result;
        }

        private synchronized List<FileData> scan(String branch) throws IOException {
            Objects.requireNonNull(scanCounts.get(branch)).incrementAndGet();
            if (failingScans.contains(branch)) {
                throw new IOException("Sensitive test repository URI");
            }
            var data = Objects.requireNonNull(branches.get(branch));
            var result = new ArrayList<FileData>();
            for (String project : data.projects()) {
                var fileData = new FileData();
                fileData.setName(project);
                fileData.setVersion(data.status().lastCommitRevision());
                result.add(fileData);
            }
            var action = beforeScanReturns.remove(branch);
            if (action != null) {
                action.run();
            }
            return result;
        }
    }

    private record BranchData(BranchStatus status,
                              @Nullable String treeRevision,
                              boolean tipAffectsPath,
                              List<String> projects) {
    }
}
