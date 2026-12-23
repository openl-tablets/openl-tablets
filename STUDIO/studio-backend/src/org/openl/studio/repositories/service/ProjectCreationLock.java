package org.openl.studio.repositories.service;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import org.openl.studio.common.exception.ConflictException;
import org.openl.util.HashingUtils;
import org.openl.util.IOUtils;

/**
 * Lets one request at a time create a project in a design repository.
 *
 * <p>The checks of a new project look at the whole repository. No branch can hold its name. Its folder cannot be in
 * another project and cannot hold one. So the lock covers the whole repository, from the checks to the end of the
 * write. An archive that overwrites a project locks that project only.
 *
 * <p>The requests that create or copy a project take the lock. The repository files API, a rename and a push to the Git
 * repository do not take it.
 *
 * <p>The instances of a cluster share the locks. A lock ends with the instance that holds it, also after a crash. It
 * has no time limit. A lock of the {@code LockRegistry} expires in seconds, but a commit with its push can take longer.
 *
 * <p>The lock does not get the commits of another instance. An instance knows them after its next fetch.
 *
 * <p>When OpenL Studio cannot use the folder of the locks, the requests of this instance still wait for each other. The
 * log names the folder.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ProjectCreationLock {

    private static final Duration WAIT = Duration.ofSeconds(15);
    private static final long RETRY_MILLIS = 100;

    @Value("${openl.home.shared}")
    private final String homeDirectory;
    /** One turn for each lock file. On some systems, the close of any channel of a file frees its lock. */
    private final Map<String, Semaphore> turns = new ConcurrentHashMap<>();

    /**
     * Takes the lock of the repository. Waits for the request that holds it.
     *
     * <p>Two requests of one user wait for each other too.
     *
     * @throws ConflictException when other requests hold the lock for longer than the wait
     */
    public Held acquire(String repositoryId) {
        return take(repositoryId, "project.create.busy.message");
    }

    /**
     * Takes the lock of one project of the repository. It does not wait for the lock of the repository.
     *
     * @param project the identity of the project in the repository
     * @throws ConflictException when other requests hold the lock for longer than the wait
     */
    public Held acquireProject(String repositoryId, String project) {
        return take(repositoryId + '\n' + project, "project.locked.message");
    }

    private Held take(String lockId, String busyMessage) {
        // A hash is a valid file name, whatever the id holds
        var file = Path.of(homeDirectory, "locks", "creation", HashingUtils.sha256Hex(lockId) + ".lock");
        var deadline = System.nanoTime() + WAIT.toNanos();
        var turn = turns.computeIfAbsent(lockId, key -> new Semaphore(1, true));
        if (!awaitTurn(turn)) {
            throw new ConflictException(busyMessage);
        }
        var taken = false;
        try {
            var channel = open(file);
            if (channel != null && !awaitLock(channel, file, deadline)) {
                IOUtils.closeQuietly(channel);
                throw new ConflictException(busyMessage);
            }
            taken = true;
            return () -> {
                IOUtils.closeQuietly(channel);
                turn.release();
            };
        } finally {
            if (!taken) {
                turn.release();
            }
        }
    }

    private static boolean awaitTurn(Semaphore turn) {
        try {
            return turn.tryAcquire(WAIT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static @Nullable FileChannel open(Path file) {
        try {
            Files.createDirectories(file.getParent());
            return FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        } catch (IOException e) {
            logUnusable(file, e);
            return null;
        }
    }

    /** Waits while another instance holds the file. On a file system without locks, there is no wait. */
    private static boolean awaitLock(FileChannel channel, Path file, long deadline) {
        try {
            while (!tryLock(channel)) {
                if (System.nanoTime() - deadline >= 0) {
                    return false;
                }
                TimeUnit.MILLISECONDS.sleep(RETRY_MILLIS);
            }
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (IOException e) {
            logUnusable(file, e);
            return true;
        }
    }

    private static boolean tryLock(FileChannel channel) throws IOException {
        try {
            return channel.tryLock() != null;
        } catch (OverlappingFileLockException e) {
            // Another OpenL Studio of the same server holds the file
            return false;
        }
    }

    private static void logUnusable(Path file, IOException e) {
        log.warn("Cannot lock the file '{}'. Projects created by other instances at the same time are not waited for.",
                file, e);
    }

    /** A lock that the caller holds and must close. The close never fails. */
    @FunctionalInterface
    public interface Held extends AutoCloseable {
        @Override
        void close();
    }
}
