package org.openl.studio.projects.service.merge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.openl.rules.workspace.ProjectId;
import org.openl.studio.projects.model.merge.MergeOpMode;
import org.openl.studio.projects.model.merge.MergeResult;

/**
 * A started merge: whether a cancel stops it, and how the editor is brought up to date once it ends.
 */
class StartedMergeTest {

    private final StartedMerge merge = StartedMerge.builder()
            .projectId(ProjectId.of("p1"))
            .currentBranch("main")
            .otherBranch("feature")
            .mode(MergeOpMode.RECEIVE)
            .userName("jdoe")
            .build();
    private final StartedMerge.Execution execution = merge.execution();

    @AfterEach
    void tearDown() {
        Thread.interrupted();
    }

    @Test
    void doesNotRunAMergeCancelledBeforeItStarts() {
        assertTrue(execution.cancel());
        assertFalse(execution.enter());
    }

    @Test
    void interruptsTheThreadThatRunsTheMerge() {
        assertTrue(execution.enter());

        assertFalse(execution.cancel());
        assertTrue(Thread.currentThread().isInterrupted());
    }

    @Test
    void letsAMergeThatPublishesItsResultFinish() {
        execution.enter();
        execution.publishing();

        assertFalse(execution.cancel());
        assertFalse(Thread.currentThread().isInterrupted());
    }

    @Test
    void doesNotInterruptTheThreadAfterTheMergeLeftIt() {
        execution.enter();
        execution.leave();

        assertTrue(execution.cancel());
        assertFalse(Thread.currentThread().isInterrupted());
    }

    @Test
    void runsUntilItsTaskEnds() {
        assertTrue(merge.isRunning());

        merge.task().complete(MergeResult.cancelled());

        assertFalse(merge.isRunning());
    }

    @Test
    void bringsTheEditorUpToDateOnceAndKeepsTheOthersWaitingForIt() throws Exception {
        var updates = new AtomicInteger();
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var first = CompletableFuture.runAsync(() -> merge.settleOnce(() -> {
            updates.incrementAndGet();
            started.countDown();
            await(release);
        }));
        assertTrue(started.await(10, TimeUnit.SECONDS));

        var second = Thread.ofPlatform().start(() -> merge.settleOnce(updates::incrementAndGet));
        Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .until(() -> second.getState() == Thread.State.BLOCKED || !second.isAlive());
        assertTrue(second.isAlive(), "The second caller waits for the first one.");

        release.countDown();
        first.get(10, TimeUnit.SECONDS);
        assertTrue(second.join(Duration.ofSeconds(10)));
        assertEquals(1, updates.get());
    }

    @Test
    void tellsTheMergeOfTheSameBranchesInTheSameDirection() {
        assertTrue(merge.isSameAs(ProjectId.of("p1"), "feature", MergeOpMode.RECEIVE));
        assertFalse(merge.isSameAs(ProjectId.of("p1"), "feature", MergeOpMode.SEND));
        assertFalse(merge.isSameAs(ProjectId.of("p1"), "main", MergeOpMode.RECEIVE));
        assertFalse(merge.isSameAs(ProjectId.of("p2"), "feature", MergeOpMode.RECEIVE));
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(10, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
