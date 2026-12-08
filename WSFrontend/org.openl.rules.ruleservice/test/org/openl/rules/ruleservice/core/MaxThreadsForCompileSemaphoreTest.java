package org.openl.rules.ruleservice.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Tests the permits {@link MaxThreadsForCompileSemaphore} hands out to the compiling threads.
 *
 * @author Yury Molchan
 */
class MaxThreadsForCompileSemaphoreTest {

    private final MaxThreadsForCompileSemaphore semaphore = MaxThreadsForCompileSemaphore.getInstance();

    @Test
    void a_task_holds_one_permit_and_gives_it_back() throws Exception {
        var permits = semaphore.availablePermits();

        var held = semaphore.run(semaphore::availablePermits);

        assertEquals(permits - 1, held);
        assertEquals(permits, semaphore.availablePermits());
    }

    @Test
    void a_nested_task_runs_under_the_permit_of_its_caller() throws Exception {
        var permits = semaphore.availablePermits();

        var held = semaphore.run(() -> semaphore.run(semaphore::availablePermits));

        assertEquals(permits - 1, held);
        assertEquals(permits, semaphore.availablePermits());
    }

    @Test
    void a_failed_task_gives_its_permit_back() {
        var permits = semaphore.availablePermits();

        assertThrows(IllegalStateException.class, () -> semaphore.run(() -> {
            throw new IllegalStateException("failed");
        }));

        assertEquals(permits, semaphore.availablePermits());
    }

    @Test
    void an_interrupted_thread_runs_nothing_and_adds_no_permit() throws Exception {
        var permits = semaphore.availablePermits();
        var ran = new boolean[1];

        Thread.currentThread().interrupt();
        try {
            assertThrows(InterruptedException.class, () -> semaphore.run(() -> ran[0] = true));
        } finally {
            // The failed wait clears the flag; clear it anyway, so that a failure here leaves other tests alone
            Thread.interrupted();
        }

        assertFalse(ran[0]);
        assertEquals(permits, semaphore.availablePermits());
        // The thread is not left marked as holding a permit: its next task takes one of its own
        assertTrue(semaphore.run(semaphore::availablePermits) < permits);
    }
}
