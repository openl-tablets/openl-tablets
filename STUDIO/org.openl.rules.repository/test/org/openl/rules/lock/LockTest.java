package org.openl.rules.lock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntFunction;
import java.util.function.Predicate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class LockTest {

    private Lock lock;
    @TempDir
    private Path tempDirectoryPath;
    static final int MAX_THREADS = Math.min(12, Runtime.getRuntime().availableProcessors() * 2);

    @BeforeEach
    void setUp() {
        lock = new Lock(tempDirectoryPath, "my/lock/id");
    }

    @Test
    void lockIdEscapingTheLocksFolderIsRejected() {
        var error = assertThrows(IllegalArgumentException.class,
                () -> new Lock(tempDirectoryPath, "../outside/id"));

        assertEquals("Lock id '../outside/id' is outside of the locks folder.", error.getMessage());
        assertFalse(tempDirectoryPath.getParent().resolve("outside").toFile().exists());
    }

    @Test
    void lockIdPointingToTheLocksFolderItselfIsRejected() {
        var error = assertThrows(IllegalArgumentException.class, () -> new Lock(tempDirectoryPath, "nested/.."));

        assertEquals("Lock id 'nested/..' is outside of the locks folder.", error.getMessage());
    }

    @Test
    void testSimpleLock() {
        var lock1 = lock.tryLock("user1");
        assertTrue(lock1);
        lock1 = lock.tryLock("user1");
        assertTrue(lock1);
        var lock2 = lock.tryLock("user2");
        assertFalse(lock2);
        lock.unlock();
        var lockInfo = lock.info();
        assertFalse(lockInfo.isLocked());
    }

    @Test
    void testSimultaneousLocks() throws IOException {
        var user1PrepareLock = lock.createLockFile("user3");
        var user2PrepareLock = lock.createLockFile("user4");
        var user2Lock = lock.finishLockCreating(user2PrepareLock);
        assertFalse(user2Lock);
        var user1Lock = lock.finishLockCreating(user1PrepareLock);
        assertTrue(user1Lock);
        var lockInfo = lock.info();
        assertEquals("user3", lockInfo.getLockedBy());
        lock.unlock();
        lockInfo = lock.info();
        assertFalse(lockInfo.isLocked());
    }

    // The pause puts a time gap between the two lock files, which the scenario is about.
    @SuppressWarnings("java:S2925")
    @Test
    void testSimultaneousLocksWithDelay() throws IOException {
        var user2PrepareLock = lock.createLockFile("user5");
        try {
            TimeUnit.MILLISECONDS.sleep(10);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        var user1PrepareLock = lock.createLockFile("user6");
        var user1Lock = lock.finishLockCreating(user1PrepareLock);
        assertFalse(user1Lock);
        var user2Lock = lock.finishLockCreating(user2PrepareLock);
        assertTrue(user2Lock);
        var lockInfo = lock.info();
        assertEquals("user5", lockInfo.getLockedBy());
        lock.unlock();
        lockInfo = lock.info();
        assertFalse(lockInfo.isLocked());
    }

    @Test
    void testSimultaneousMultiThreadsForDifferentUsers() throws InterruptedException {
        takeTheLockInManyThreads(i -> "user" + i, 100, lock::tryLock);
    }

    /**
     * Threads without a user name write lock files of one name, and still only one of them holds the lock at a time.
     */
    @Test
    void testSimultaneousMultiThreadsWithoutUserName() throws InterruptedException {
        takeTheLockInManyThreads(i -> "", 100, lock::tryLock);
    }

    @Test
    void testSimultaneousMultiThreadsWithWaiting() throws InterruptedException {
        // The file lock elects a winner by last-modified time; on a coarse-mtime CI that degrades to a
        // deterministic filename tie-break, so the losing threads make no progress until the winners drain
        // their own work. That contention is self-terminating, so the retry only has to outlast it. Cap the
        // whole flow with one shared deadline — not an independent budget per attempt — so a genuinely stuck
        // lock fails in bounded time instead of attempts x the wait, while a healthy run (which drains well
        // inside the deadline) still lands every acquisition. The old 100 attempts / 30 s-per-attempt pairing
        // let the window outlast one attempt's budget, timing out a single acquisition of 800 ("799 != 800").
        var attempts = 50;
        var deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(90);

        var taken = takeTheLockInManyThreads(i -> "user" + i, attempts, userName -> {
            var remainingMillis = deadline - System.currentTimeMillis();
            return remainingMillis > 0 && lock.tryLock(userName, remainingMillis, TimeUnit.MILLISECONDS);
        });

        assertEquals(MAX_THREADS * attempts, taken);
    }

    /**
     * Lets threads take and release the lock again and again, each under the user name the function gives it.
     *
     * <p>A thread that holds the lock checks that no other thread holds it at the same time. The first failure of a
     * thread, such as an exception of the lock, ends all threads and fails the test.
     *
     * @return how many times the lock was taken
     */
    private int takeTheLockInManyThreads(IntFunction<String> userName, int attempts, Predicate<String> tryLock)
            throws InterruptedException {
        var failure = new AtomicReference<Throwable>();
        var holders = new AtomicInteger();
        var taken = new AtomicInteger();
        var threads = new ArrayList<Thread>();
        for (var i = 0; i < MAX_THREADS; i++) {
            var user = userName.apply(i);
            threads.add(Thread.ofPlatform().start(() -> {
                for (var j = 0; j < attempts && failure.get() == null; j++) {
                    try {
                        if (tryLock.test(user)) {
                            taken.incrementAndGet();
                            holdAlone(holders);
                            lock.unlock();
                        }
                    } catch (RuntimeException | AssertionError e) {
                        failure.compareAndSet(null, e);
                    }
                }
            }));
        }
        for (var thread : threads) {
            thread.join();
        }
        if (failure.get() != null) {
            fail("A thread failed.", failure.get());
        }
        return taken.get();
    }

    private static void holdAlone(AtomicInteger holders) {
        var others = holders.getAndIncrement();
        for (var k = 0; k <= 1000; k++) {
            Thread.yield();
        }
        others += holders.decrementAndGet();
        assertEquals(0, others, "Several threads hold the lock at the same time.");
    }

    @Test
    void testTryLockWithTimeout() {
        var lock1 = lock.tryLock("user1");
        assertTrue(lock1);
        var lock2 = lock.tryLock("user2", 1, TimeUnit.SECONDS);
        assertFalse(lock2);
        lock.unlock();
        lock2 = lock.tryLock("user2");
        assertTrue(lock2);
        lock.unlock();
        var lockInfo = lock.info();
        assertFalse(lockInfo.isLocked());
    }

    /** A lock held for an id nested in the id of the lock leaves the lock free to take. */
    @Test
    void lockOfANestedIdLeavesTheLockFree() {
        var nested = new Lock(tempDirectoryPath, "my/lock/id/nested");
        assertTrue(nested.tryLock("user2"));
        try {
            assertTrue(lock.tryLock("user1"));
            assertEquals("user1", lock.info().getLockedBy());
            assertEquals("user2", nested.info().getLockedBy());
        } finally {
            lock.unlock();
            nested.unlock();
        }
    }

    /**
     * A lock file that another thread of the same user is still creating keeps the lock untaken. The attempt does not
     * fail and leaves that lock file in place.
     */
    @Test
    void lockFileOfTheSameUserInProgressLeavesTheLockUntaken() throws IOException {
        var lockFolder = Files.createDirectories(tempDirectoryPath.resolve("my/lock/id"));
        var inProgress = Files.createFile(lockFolder.resolve(Integer.toString("user1".hashCode(), 24) + ".lock"));

        assertFalse(lock.tryLock("user1"));

        assertTrue(Files.exists(inProgress));
        assertFalse(lock.info().isLocked());
    }

    /**
     * A lock file that cannot be written, as on a full disk, fails the lock at once with its cause instead of
     * waiting for the timeout as if another user held it.
     */
    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "Windows reports a file on the way of a folder as a missing folder")
    void lockFileThatCannotBeWrittenFailsWithItsCause() throws IOException {
        Files.writeString(tempDirectoryPath.resolve("my"), "a file in place of the lock folder");

        var error = assertThrows(UncheckedIOException.class, () -> lock.tryLock("user1", 1, TimeUnit.MINUTES));

        assertTrue(error.getMessage().startsWith("Cannot create a lock: "), error.getMessage());
        assertInstanceOf(FileSystemException.class, error.getCause());
        assertFalse(lock.info().isLocked());
    }
}
