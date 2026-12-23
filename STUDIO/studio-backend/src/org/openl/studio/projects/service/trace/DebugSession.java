package org.openl.studio.projects.service.trace;

import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.Locked;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.rules.ui.KeptLibraries;
import org.openl.rules.workspace.ProjectId;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.projects.model.trace.TraceDebugMapper;

/**
 * One interactive debug session: a running (or suspended) rule execution and the data needed to
 * inspect it. At most one session is active per user.
 */
@Getter
@RequiredArgsConstructor
public final class DebugSession {

    private static final long TERMINATE_JOIN_MILLIS = 2_000;

    private final ProjectId projectId;
    private final String tableId;
    private final TraceDebugger debugger;
    private final @Nullable ClassLoader classLoader;

    /** Replays the traced execution with a fresh tracer, so the full tree can be exported on demand. */
    private final @Nullable TraceReplay replay;

    /**
     * The key each parameter of the traced test case is referred to by in its data table, by parameter name -
     * `Sara` for a driver the case takes from a data table by name. Empty for a trace of a rule table, whose
     * input names no data table row.
     */
    private final Map<String, String> caseKeys;

    /**
     * Identity of this session, carried by every stack view and WebSocket status event. Sessions of the
     * same user and table share one notification topic, so without it a client could not tell a stale
     * session's terminal event (reaped in the background) from its own.
     */
    private final String id;

    /** The libraries of the traced project. */
    @Getter(AccessLevel.NONE)
    private final KeptLibraries libraries;

    /** Whoever needs the libraries now: the session until it ends, and each export. */
    @Getter(AccessLevel.NONE)
    private final AtomicInteger libraryUsers = new AtomicInteger(1);

    @Getter(AccessLevel.NONE)
    private final AtomicBoolean terminated = new AtomicBoolean();

    /**
     * Serialises controller-side stack inspection against the commands that unpark the worker. A frame's
     * step and condition lists are read while the worker is suspended; without this lock a concurrent
     * step or resume could unpark the worker mid-read and mutate them.
     */
    @Getter(AccessLevel.NONE)
    private final ReentrantLock lock = new ReentrantLock();

    /**
     * Lazily-built mapper shared for the whole session. Building it (a Jackson object mapper plus a JSON
     * schema generator) is expensive, and the project's class graph is stable while the session runs, so
     * it is built once on first inspection instead of per request.
     */
    @Getter(AccessLevel.NONE)
    private final AtomicReference<@Nullable TraceDebugMapper> mapperCache = new AtomicReference<>();

    /** Wall-clock of the last controller access; drives idle reaping. */
    private volatile long lastAccessMillis = System.currentTimeMillis();

    /** Record a controller access so the idle reaper does not reclaim an active session. */
    public void touch() {
        lastAccessMillis = System.currentTimeMillis();
    }

    /** Run a stack inspection under the session lock so it cannot interleave with a step or resume. */
    @Locked("lock")
    public <T> T inLock(Supplier<T> action) {
        return action.get();
    }

    /** Run a command under the session lock so it cannot interleave with a concurrent inspection. */
    public void inLock(Runnable action) {
        inLock(() -> {
            action.run();
            return null;
        });
    }

    /** Return the session mapper, building it once via {@code factory} on first use. */
    public TraceDebugMapper mapper(Supplier<TraceDebugMapper> factory) {
        var existing = mapperCache.get();
        // Build off the fast path once set; on a first-use race updateAndGet keeps the first writer's instance.
        if (existing != null) {
            return existing;
        }
        return mapperCache.updateAndGet(current -> current != null ? current : factory.get());
    }

    /**
     * Runs the action with the libraries of the traced project open. A session that ends meanwhile leaves them open
     * until the action ends.
     *
     * <p>When the project is closed or deleted, or its branch is switched, its libraries are closed at once. The rules
     * may fail then, so what the action did is refused.
     *
     * @throws NotFoundException when the session has ended already, or when the libraries were closed under the action
     */
    public void withLibraries(Runnable action) {
        if (libraryUsers.getAndUpdate(users -> users == 0 ? 0 : users + 1) == 0) {
            throw new NotFoundException("trace.execution.task.message");
        }
        try {
            action.run();
            if (!libraries.areOpen()) {
                throw new NotFoundException("trace.execution.task.message");
            }
        } finally {
            endLibraryUse();
        }
    }

    /**
     * Cancel the session, releasing the worker thread and the libraries it runs on. Never blocks on the session lock
     * so it preempts.
     */
    public void terminate() {
        try {
            debugger.terminate(TERMINATE_JOIN_MILLIS);
        } finally {
            if (terminated.compareAndSet(false, true)) {
                endLibraryUse();
            }
        }
    }

    private void endLibraryUse() {
        if (libraryUsers.decrementAndGet() == 0) {
            libraries.release();
        }
    }
}
