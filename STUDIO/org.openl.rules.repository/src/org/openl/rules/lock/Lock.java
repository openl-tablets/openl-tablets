package org.openl.rules.lock;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.HashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.util.CollectionUtils;
import org.openl.util.FileUtils;
import org.openl.util.PropertiesUtils;

/**
 * Shareable, file based locking system.
 *
 * @author Yury Molchan
 */
@Slf4j
public class Lock {

    private static final String READY_LOCK = "ready.lock";
    private static final int WRITE_ATTEMPTS = 5;

    // lock info
    private static final String USER_NAME = "user";
    private static final String DATE = "date";

    private final Path locksLocation;
    private final Path lockPath;

    Lock(Path locksLocation, String lockId) {
        this.locksLocation = locksLocation.toAbsolutePath().normalize();
        this.lockPath = resolveLockPath(this.locksLocation, lockId);
    }

    /**
     * Resolves the folder keeping the lock files of the given lock ID.
     *
     * <p>The ID comes from user input, so it is kept inside the locks folder.
     *
     * @throws IllegalArgumentException if the ID names a location outside of the locks folder
     */
    private static Path resolveLockPath(Path locksLocation, String lockId) {
        var lockPath = locksLocation.resolve(lockId).normalize();
        if (!lockPath.startsWith(locksLocation) || lockPath.equals(locksLocation)) {
            throw new IllegalArgumentException("Lock id '%s' is outside of the locks folder.".formatted(lockId));
        }
        return lockPath;
    }

    /**
     * Takes the lock for the user unless another user holds it.
     *
     * @return whether the user holds the lock
     * @throws UncheckedIOException if the lock file cannot be written, for example when the disk is full
     */
    public boolean tryLock(String lockedBy) {
        var info = info();
        if (info.isLocked()) {
            // If lockedBy is empty, will return false. Cannot lock second time with empty user.
            return !info.getLockedBy().isEmpty() && info.getLockedBy().equals(lockedBy);
        }
        var prepareLock = createLockFile(lockedBy);
        var lockAcquired = false;
        try {
            lockAcquired = prepareLock != null && finishLockCreating(prepareLock);
        } catch (Exception e) {
            log.info("Failure to create a lock file '{}'. Because of {} : {}",
                    lockPath,
                    e.getClass().getName(),
                    e.getMessage());
        } finally {
            if (!lockAcquired) {
                // Delete because of it loos lock
                deleteLockAndFolders(prepareLock);
            }
        }
        return lockAcquired;
    }

    public boolean tryLock(String lockedBy, long time, TimeUnit unit) {
        var millisTimeout = unit.toMillis(time);
        var deadline = System.currentTimeMillis() + millisTimeout;
        var result = tryLock(lockedBy);
        while (!result && !Thread.currentThread().isInterrupted()) {
            var restTime = deadline - System.currentTimeMillis();
            if (restTime <= 0) {
                // No time for waiting! Exit.
                break;
            }

            // 1 is guaranty non zero sleep time
            var sleepTime = Math.min(restTime / 10 + 1, ThreadLocalRandom.current().nextLong(20, 1000));
            try {
                TimeUnit.MILLISECONDS.sleep(sleepTime);
                result = tryLock(lockedBy);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                // Thread is interrupted. The loop condition quits the loop.
            }
        }
        return result;
    }

    public void unlock() {
        unlock(false);
    }

    public void forceUnlock() {
        unlock(true);
    }

    private void unlock(boolean force) {
        try {
            if (force) {
                FileUtils.delete(lockPath);
            } else {
                Files.deleteIfExists(lockPath.resolve(READY_LOCK));
            }
            deleteEmptyParentFolders();
        } catch (FileNotFoundException ignored) {
            // Ignored
            // It was already deleted
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private void deleteEmptyParentFolders() {
        var folder = lockPath;
        while (!folder.equals(locksLocation) && deleteEmptyFolder(folder)) {
            folder = folder.getParent();
        }
    }

    /** Deletes the folder if nothing is left in it, telling whether it was deleted. */
    private static boolean deleteEmptyFolder(Path folder) {
        try {
            Files.delete(folder);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    public LockInfo info() {
        var lock = lockPath.resolve(READY_LOCK);
        if (!Files.isRegularFile(lock)) {
            return LockInfo.NO_LOCK;
        }
        var properties = new HashMap<String, String>();
        try {
            PropertiesUtils.load(lock, properties::put);
            var userName = properties.get(USER_NAME);
            var stringDate = properties.get(DATE);
            return new LockInfo(parseDate(stringDate), userName);
        } catch (NoSuchFileException e) {
            // Lock can be deleted in another thread
            return LockInfo.NO_LOCK;
        } catch (IOException e) {
            log.info("Impossible to read the lock file.", e);
            // Lock file exists but failed to retrieve lock info.
            return new LockInfo(Instant.now(), null);
        }
    }

    private static Instant parseDate(@Nullable String stringDate) {
        try {
            return Instant.parse(stringDate);
        } catch (Exception e) {
            log.warn("Failed to parse date '{}'.", stringDate, e);
            return Instant.ofEpochMilli(0);
        }
    }

    /**
     * Writes the lock file of the user, which the user then competes with.
     *
     * <p>Another thread that releases a lock of the same repository may delete an empty folder of the lock at the
     * same moment. Some file systems, such as APFS on macOS, then refuse the folder or the lock file with an error
     * other than a missing file. So a refused lock file is tried again a few times before the failure is reported.
     *
     * @return the lock file, or {@code null} when another thread holds or removes the lock at the same time
     * @throws UncheckedIOException if the lock file cannot be written, for example when the disk is full
     */
    @Nullable Path createLockFile(String userName) {
        var lock = lockPath.resolve(Integer.toString(userName.hashCode(), 24) + ".lock");
        for (var attempt = 1;; attempt++) {
            try {
                return writeLockFileInItsFolder(lock, userName);
            } catch (FileAlreadyExistsException | AccessDeniedException | NoSuchFileException e) {
                // Another thread of the same user holds the lock file, or another thread removes the folder of the
                // lock while unlocking.
                return null;
            } catch (IOException e) {
                deleteEmptyParentFolders();
                if (attempt == WRITE_ATTEMPTS) {
                    throw new UncheckedIOException("Cannot create a lock: " + e.getMessage(), e);
                }
            }
        }
    }

    private @Nullable Path writeLockFileInItsFolder(Path lock, String userName) throws IOException {
        var folder = Files.createDirectories(lockPath);
        // A lock id that stays inside the locks folder can still be led out of it by a link on the way,
        // which the id alone does not show. The real path does.
        if (!folder.toRealPath().startsWith(locksLocation.toRealPath())) {
            log.warn("A lock folder is led outside of the locks folder by a link.");
            return null;
        }
        writeLockFile(lock, userName);
        return lock;
    }

    /**
     * Writes a new lock file. A lock file that is created but not written completely is deleted. A lock file that
     * cannot be created is left as it is: it may belong to another thread of the same user.
     */
    private static void writeLockFile(Path lock, String userName) throws IOException {
        Writer writer = Files.newBufferedWriter(lock, StandardOpenOption.CREATE_NEW);
        try (writer) {
            writer.write("#Lock info\n");
            writer.append("user=").append(userName).write('\n');
            writer.append("date=").append(Instant.now().toString()).write('\n');
        } catch (IOException e) {
            FileUtils.deleteQuietly(lock);
            throw e;
        }
    }

    // Two lockers that both pass need an atomic lock protocol on the file system to tell them apart.
    @SuppressWarnings("java:S1134")
    boolean finishLockCreating(Path lock) throws IOException {
        // A subfolder keeps the lock of a nested id, not a rival lock file of this one
        var files = lockPath.toFile().listFiles(File::isFile);
        if (CollectionUtils.isEmpty(files)) {
            // We assume that at this step we must have one current lock file in the folder at least.
            // So, if there is an empty folder, then unlock is happened, and the lock file has been deleted.
            return false;
        }
        try {
            var lockName = lock.getFileName();
            FileTime current = Files.getLastModifiedTime(lock);
            for (File file : files) {
                var anotherName = file.toPath().getFileName();
                FileTime another = Files.getLastModifiedTime(file.toPath());
                if (current.compareTo(
                        another) > 0 || (current.compareTo(another) == 0 && lockName.compareTo(anotherName) > 0)) {
                    return false;
                }
            }
        } catch (IOException e) {
            return false;
        }
        Files.move(lock, lockPath.resolve(READY_LOCK)); // FIXME: sometimes it pass incorrectly
        return true;
    }

    private void deleteLockAndFolders(Path lock) {
        try {
            if (lock != null) {
                Files.delete(lock);
            }
            deleteEmptyParentFolders();
        } catch (Exception ex) {
            log.error(ex.getMessage(), ex);
        }
    }
}
