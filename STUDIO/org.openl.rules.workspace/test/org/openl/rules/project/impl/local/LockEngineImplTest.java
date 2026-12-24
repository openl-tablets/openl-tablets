package org.openl.rules.project.impl.local;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Releasing the locks of a repository frees every project of it, in every branch, and keeps the locks of the other
 * repositories. A forced unlock of a project waits for the other work on the locks to end.
 *
 * @author Yury Molchan
 */
class LockEngineImplTest {

    @TempDir
    Path workspaces;

    @Test
    void releasesTheLocksOfOneRepositoryOnly() {
        var engine = LockEngineImpl.create(workspaces.toFile(), "projects");
        assertTrue(engine.tryLock("design", null, "P1", "user1"));
        assertTrue(engine.tryLock("design", "feature/x", "P2", "user1"));
        assertTrue(engine.tryLock("design2", null, "P1", "user1"));

        engine.forceUnlockRepository("design");

        assertFalse(engine.getLockInfo("design", null, "P1").isLocked());
        assertFalse(engine.getLockInfo("design", "feature/x", "P2").isLocked());
        assertTrue(engine.getLockInfo("design2", null, "P1").isLocked());
        assertTrue(engine.tryLock("design", null, "P1", "admin"));
    }

    @Test
    void releasingARepositoryWithoutLocksDoesNothing() {
        var engine = LockEngineImpl.create(workspaces.toFile(), "projects");

        engine.forceUnlockRepository("design");

        assertTrue(engine.tryLock("design", null, "P1", "admin"));
    }

    @Test
    void aForcedUnlockWaitsForTheOtherWorkOnTheLocks() throws InterruptedException {
        var engine = LockEngineImpl.create(workspaces.toFile(), "projects");
        assertTrue(engine.tryLock("design", null, "P1", "user1"));
        Thread unlock;

        // The monitor of the engine guards its work on the locks
        synchronized (engine) {
            unlock = Thread.ofPlatform().start(() -> engine.forceUnlock("design", null, "P1"));

            assertEquals(Thread.State.BLOCKED, blockedOrTerminated(unlock), "the forced unlock waits");
            assertTrue(engine.getLockInfo("design", null, "P1").isLocked());
        }
        unlock.join(10_000);

        assertFalse(engine.getLockInfo("design", null, "P1").isLocked());
    }

    /** The state of a thread once it waits for a monitor or ends, whichever comes first. */
    private static Thread.State blockedOrTerminated(Thread thread) {
        return await().atMost(Duration.ofSeconds(10))
                .pollDelay(Duration.ZERO)
                .pollInterval(Duration.ofMillis(1))
                .until(thread::getState, state -> state == Thread.State.BLOCKED || state == Thread.State.TERMINATED);
    }
}
