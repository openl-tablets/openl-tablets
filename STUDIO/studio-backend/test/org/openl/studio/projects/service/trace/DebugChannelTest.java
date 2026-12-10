package org.openl.studio.projects.service.trace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.openl.studio.projects.model.trace.DebugStatus;

/**
 * The hand-over between the thread that runs the rules under the debugger and the thread that drives it.
 */
class DebugChannelTest {

    private static final long WAIT = TimeUnit.SECONDS.toMillis(10);

    private final DebugChannel channel = new DebugChannel();

    /** Releases a worker a failed test left halted. */
    @AfterEach
    void tearDown() {
        channel.requestTerminate();
    }

    private CompletableFuture<DebugCommand> halt() {
        return CompletableFuture.supplyAsync(channel::awaitCommand);
    }

    @Test
    void passesTheCommandOfTheControllerToTheHaltedWorker() throws Exception {
        channel.markRunning();
        assertEquals(DebugStatus.RUNNING, channel.status());

        var worker = halt();

        assertEquals(DebugStatus.SUSPENDED, channel.awaitHalt(0, WAIT));
        assertEquals(1, channel.haltCount());
        channel.postCommand(DebugCommand.STEP_OVER);
        assertEquals(DebugCommand.STEP_OVER, worker.get(WAIT, TimeUnit.MILLISECONDS));
        assertEquals(DebugStatus.RUNNING, channel.status());
    }

    @Test
    void waitsForTheNextHaltAndNotTheOneTheWorkerResumedFrom() throws Exception {
        var first = halt();
        assertEquals(DebugStatus.SUSPENDED, channel.awaitHalt(0, WAIT));
        var halts = channel.haltCount();
        channel.postCommand(DebugCommand.RESUME);
        first.get(WAIT, TimeUnit.MILLISECONDS);

        assertEquals(DebugStatus.RUNNING, channel.awaitHalt(halts, 50));

        var second = halt();
        assertEquals(DebugStatus.SUSPENDED, channel.awaitHalt(halts, WAIT));
        assertEquals(halts + 1, channel.haltCount());
        channel.postCommand(DebugCommand.STEP_INTO);
        assertEquals(DebugCommand.STEP_INTO, second.get(WAIT, TimeUnit.MILLISECONDS));
    }

    @Test
    void ignoresACommandWhileTheWorkerRuns() throws Exception {
        channel.markRunning();
        channel.postCommand(DebugCommand.RESUME);

        var worker = halt();
        channel.awaitHalt(0, WAIT);
        assertFalse(worker.isDone());
        channel.postCommand(DebugCommand.STEP_OUT);
        assertEquals(DebugCommand.STEP_OUT, worker.get(WAIT, TimeUnit.MILLISECONDS));
    }

    @Test
    void unwindsTheHaltedWorkerWhenTerminationIsRequested() {
        var worker = halt();
        channel.awaitHalt(0, WAIT);

        channel.requestTerminate();

        var e = assertThrows(ExecutionException.class,
                () -> worker.get(WAIT, TimeUnit.MILLISECONDS));
        assertInstanceOf(DebugTerminationError.class, e.getCause());
        assertTrue(channel.isTerminateRequested());
        channel.markTerminated();
        assertEquals(DebugStatus.TERMINATED, channel.awaitHalt(0, WAIT));
    }

    @Test
    void doesNotHaltAWorkerAfterTerminationIsRequested() {
        channel.requestTerminate();

        assertThrows(DebugTerminationError.class, channel::awaitCommand);
    }

    @Test
    void wakesTheControllerWhenTheWorkerFinishes() throws Exception {
        var controller = CompletableFuture.supplyAsync(() -> channel.awaitHalt(0, WAIT));

        channel.markCompleted();

        assertEquals(DebugStatus.COMPLETED, controller.get(WAIT, TimeUnit.MILLISECONDS));
        assertEquals(DebugStatus.COMPLETED, channel.awaitHalt(5, WAIT));
    }

    @Test
    void reportsAFailedRun() {
        channel.markError();

        assertEquals(DebugStatus.ERROR, channel.awaitHalt(0, WAIT));
    }

    @Test
    void givesUpWaitingAfterTheTimeout() {
        assertEquals(DebugStatus.PENDING, channel.awaitHalt(0, 20));
    }

    @Test
    void stopsWaitingAndKeepsTheInterruptOfTheController() {
        Thread.currentThread().interrupt();
        try {
            assertEquals(DebugStatus.PENDING, channel.awaitHalt(0, WAIT));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }
}
