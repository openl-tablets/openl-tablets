package org.openl.studio.repositories.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.studio.common.exception.ConflictException;
import org.openl.util.HashingUtils;

class ProjectCreationLockTest {

    @TempDir
    private Path home;
    private ProjectCreationLock creationLock;

    @BeforeEach
    void setUp() {
        creationLock = new ProjectCreationLock(home.toString());
    }

    @Test
    void aRequestWaitsUntilTheOtherOneIsFinished() throws Exception {
        var first = creationLock.acquire("design");
        var second = CompletableFuture.supplyAsync(() -> creationLock.acquire("design"));
        assertThrows(TimeoutException.class, () -> second.get(200, TimeUnit.MILLISECONDS));

        first.close();

        second.get(10, TimeUnit.SECONDS).close();
        assertFree("design");
    }

    @Test
    void aRequestThatStopsWaitingIsRefusedAndLeavesTheLock() throws Exception {
        try (var ignored = creationLock.acquire("design")) {
            assertRefused("project.create.busy.message", () -> creationLock.acquire("design"));
        }
        assertFree("design");
    }

    @Test
    void repositoriesDoNotWaitForEachOther() {
        try (var ignored = creationLock.acquire("design")) {
            assertDoesNotThrow(() -> creationLock.acquire("other").close());
        }
    }

    @Test
    void aProjectIsLockedApartFromTheOthersAndFromTheRepository() {
        try (var ignored = creationLock.acquireProject("design", "main\nshelf/Rating")) {
            creationLock.acquire("design").close();
            creationLock.acquireProject("design", "main\nshelf/Policy").close();
            assertRefused("project.locked.message",
                    () -> creationLock.acquireProject("design", "main\nshelf/Rating"));
        }
    }

    /** Another instance of a cluster holds the lock. After its crash, nothing blocks the creations. */
    @Test
    void aLockOfAnotherInstanceIsWaitedForAndEndsWithTheInstance() throws Exception {
        var file = home.resolve("locks/creation").resolve(HashingUtils.sha256Hex("design") + ".lock");
        Files.createDirectories(file.getParent());
        var classes = Path.of(Instance.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        var instance = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", classes.toString(), Instance.class.getName(), file.toString())
                .redirectError(ProcessBuilder.Redirect.INHERIT)
                .start();
        try {
            assertEquals('L', instance.getInputStream().read());
            var waiting = CompletableFuture.supplyAsync(() -> creationLock.acquire("design"));
            assertThrows(TimeoutException.class, () -> waiting.get(500, TimeUnit.MILLISECONDS));

            instance.destroyForcibly();

            waiting.get(10, TimeUnit.SECONDS).close();
        } finally {
            instance.destroyForcibly();
        }
    }

    /** The request that stops the wait for another instance keeps nothing, so the next request gets the lock. */
    @Test
    void aRequestRefusedDuringAWaitForAnotherInstanceLeavesTheLock() throws Exception {
        var request = new FutureTask<>(() -> creationLock.acquire("design"));
        try (var ignored = new ProjectCreationLock(home.toString()).acquire("design")) {
            var thread = Thread.startVirtualThread(request);
            assertThrows(TimeoutException.class, () -> request.get(300, TimeUnit.MILLISECONDS));

            thread.interrupt();

            var refused = assertThrows(ExecutionException.class, () -> request.get(5, TimeUnit.SECONDS));
            assertInstanceOf(ConflictException.class, refused.getCause());
        }
        assertFree("design");
    }

    /** A file is in place of the locks folder, so only the requests of this instance wait for each other. */
    @Test
    void projectsAreCreatedWithoutTheFolderOfTheLocks() throws Exception {
        Files.writeString(home.resolve("locks"), "not a folder");

        try (var ignored = creationLock.acquire("design")) {
            assertRefused("project.create.busy.message", () -> creationLock.acquire("design"));
        }
        assertFree("design");
    }

    private void assertFree(String repositoryId) throws Exception {
        CompletableFuture.runAsync(() -> creationLock.acquire(repositoryId).close()).get(5, TimeUnit.SECONDS);
    }

    private static void assertRefused(String message, Runnable request) {
        // An interrupted wait for the lock ends at once instead of after its time
        Thread.currentThread().interrupt();
        try {
            var refused = assertThrows(ConflictException.class, request::run);
            assertEquals("openl.error.409." + message, refused.getErrorCode());
        } finally {
            assertTrue(Thread.interrupted());
        }
    }

    /** Holds the given lock file until the end of the process. */
    static final class Instance {
        public static void main(String[] args) throws IOException {
            try (var channel = FileChannel.open(Path.of(args[0]), StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE); var ignored = channel.lock()) {
                System.out.print('L');
                System.out.flush();
                System.in.read();
            }
        }
    }
}
