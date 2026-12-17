package org.openl.studio.compare.service;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Function;
import jakarta.annotation.PreDestroy;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.Synchronized;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import org.openl.studio.session.ClientSessionScope;
import org.openl.util.RuntimeExceptionWrapper;

/**
 * The comparisons a client is working on: a browser session, or the credentials of a stateless client.
 *
 * <p>A client holds a few comparisons at once, so a comparison open in one tab, or read by one request of an agent,
 * stays while another one is started. A comparison keeps both workbooks open, so their number is bounded: starting
 * one more than {@value #HELD} releases the one started first. A comparison is released when the client drops it,
 * and every one when the client ends.
 *
 * <p>A comparison is read while it is held only: a request reading it keeps its workbooks open until it is done, so a
 * comparison released meanwhile is closed after that request.
 */
@Slf4j
@Component
@ClientSessionScope
@RequiredArgsConstructor
public class ComparisonRegistry {

    /** A comparison held, with the lease the requests reading it take and whether it was closed. */
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class Entry {
        private final List<Path> files;
        private final CompletableFuture<? extends Closeable> task;
        private final ReadWriteLock lease = new ReentrantReadWriteLock();
        /** Whether the workbooks are closed; written and read under the lease. */
        private boolean closed;
    }

    /** The most comparisons a client holds at once. */
    static final int HELD = 4;

    private final ComparisonFileStore fileStore;

    /** The comparisons held, the one started first at the head; read and written under its own lock. */
    private final LinkedHashMap<String, Entry> entries = new LinkedHashMap<>();

    /**
     * Takes a started comparison as one of this session. When the session holds {@value #HELD} already, the one
     * started first is released.
     *
     * @param id    identifier of the comparison
     * @param files the compared files, deleted when the comparison is released
     * @param task  the comparison itself: of two versions, or of the base and the two versions of a conflict
     */
    public void register(String id, List<Path> files, CompletableFuture<? extends Closeable> task) {
        var released = new ArrayList<@Nullable Entry>();
        synchronized (entries) {
            released.add(entries.putLast(id, new Entry(List.copyOf(files), task)));
            while (entries.size() > HELD) {
                released.add(entries.pollFirstEntry().getValue());
            }
        }
        // Released outside the lock: a release waits for the requests still reading the comparison
        released.forEach(this::release);
    }

    @Synchronized("entries")
    private @Nullable Entry entry(String id) {
        return entries.get(id);
    }

    /**
     * Tells whether the named comparison is the one this session holds.
     *
     * @param id identifier of the comparison
     * @return true when this session holds it
     */
    public boolean has(String id) {
        return entry(id) != null;
    }

    /**
     * Tells whether the named comparison has finished, successfully or not.
     *
     * @param id identifier of the comparison
     * @return true when it is this session's comparison and it has finished
     */
    public boolean isDone(String id) {
        var entry = entry(id);
        return entry != null && entry.task.isDone();
    }

    /**
     * Reads what the named comparison found. Its workbooks stay open while the reader runs, even when the comparison
     * is released meanwhile.
     *
     * @param id     identifier of the comparison
     * @param reader reads the comparison: of two versions, or of the base and the two versions of a conflict
     * @return what the reader made of the comparison, or null when this session holds no such finished comparison
     * @throws RuntimeException what the comparison failed with
     */
    public <T> @Nullable T read(String id, Function<? super Closeable, T> reader) {
        var entry = entry(id);
        if (entry == null) {
            return null;
        }
        var comparison = resultOf(entry);
        if (comparison == null) {
            return null;
        }
        var lease = entry.lease.readLock();
        lease.lock();
        try {
            return entry.closed ? null : reader.apply(comparison);
        } finally {
            lease.unlock();
        }
    }

    private static @Nullable Closeable resultOf(Entry entry) {
        var task = entry.task;
        if (!task.isDone() || task.isCancelled()) {
            return null;
        }
        try {
            return task.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (ExecutionException e) {
            // The caller asked for the comparison, not for the plumbing that ran it: report what it
            // failed with rather than the wrapper the future kept it in.
            throw RuntimeExceptionWrapper.wrap(e.getCause() == null ? e : e.getCause());
        }
    }

    /**
     * Releases the named comparison, when this session still holds it.
     *
     * @param id identifier of the comparison
     */
    public void drop(String id) {
        release(take(id));
    }

    @Synchronized("entries")
    private @Nullable Entry take(String id) {
        return entries.remove(id);
    }

    @PreDestroy
    void clear() {
        List<Entry> dropped;
        synchronized (entries) {
            dropped = List.copyOf(entries.values());
            entries.clear();
        }
        dropped.forEach(this::release);
    }

    /**
     * Lets a comparison go, closing the workbooks it holds open and deleting its files once it stops reading
     * them. A comparison the user has abandoned still runs to its end: only its own thread can put down the
     * workbooks it reads. A request still reading the comparison finishes before the workbooks are closed.
     */
    private void release(@Nullable Entry entry) {
        if (entry != null) {
            entry.task.whenComplete((result, error) -> {
                var lease = entry.lease.writeLock();
                lease.lock();
                try {
                    entry.closed = true;
                    if (result != null) {
                        close(result);
                    }
                } finally {
                    lease.unlock();
                }
                fileStore.delete(entry.files);
            });
        }
    }

    /**
     * Closes the workbooks a comparison holds open. A workbook that does not close is only logged.
     */
    static void close(Closeable comparison) {
        try {
            comparison.close();
        } catch (IOException e) {
            // Nothing is left to read from a released comparison: a workbook that does not close is only logged.
            log.warn("Cannot close the workbooks of a comparison", e);
        }
    }
}
