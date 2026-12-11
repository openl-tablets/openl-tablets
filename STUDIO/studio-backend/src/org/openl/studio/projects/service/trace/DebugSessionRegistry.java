package org.openl.studio.projects.service.trace;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import jakarta.annotation.PreDestroy;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import org.openl.rules.ui.WorkspaceResetEvent;
import org.openl.rules.workspace.ProjectId;
import org.openl.studio.session.ClientSessionScope;

/**
 * Client-scoped holder for the user's active debug session and breakpoints.
 *
 * <p>Holds at most one debug session; starting a new one terminates the previous. Breakpoints persist
 * across runs so the user can set them before starting and they apply to the next run. Everything is
 * released when a new session starts, on explicit cancel, when the workspace is reset, or when the client
 * ends — its HTTP session, or the idle credentials of a stateless client.
 *
 * <p>It also keeps the executed trees of the business-view runs ({@link TraceTreeSnapshot}), one for each run, so
 * every open trace window loads the deep branches of its own run. A tree outlives its session: the clicks that re-run
 * the calculation start and cancel sessions of their own. A tree is released by its window (a new run, the window
 * closing), when the workspace is reset, when the client ends, or once idle; ending a session leaves them. Any trace
 * request of the client counts as an access to its trees.
 */
@Slf4j
@Component
@ClientSessionScope
@RequiredArgsConstructor
public class DebugSessionRegistry {

    /** How many tables the input of their last launch is kept for. */
    private static final int MAX_LAUNCHES = 16;

    private final AtomicReference<DebugSession> ref = new AtomicReference<>();
    /** The kept trees by run. Guarded by this registry, so a tree is never kept and released at once. */
    private final Map<String, TraceTreeSnapshot> trees = new HashMap<>();
    /** Replaced whole, so a read never meets a set half replaced. */
    private volatile Set<String> breakpoints = Set.of();
    private volatile Set<String> watches = Set.of();
    private final DebugSessionReaper reaper;
    /**
     * The input of the last launch of each table, kept so a restart (profiling toggle, replay) can re-run with the
     * same input. Only the tables launched last are kept. Guarded by itself.
     */
    private final Map<Launch, @Nullable String> launches = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Launch, @Nullable String> eldest) {
            return size() > MAX_LAUNCHES;
        }
    };

    /** A table of a project a trace was launched on. */
    private record Launch(ProjectId projectId, String tableId) {
    }

    /**
     * The input JSON the last trace of the given table was launched with. Survives a session cancel and the launch
     * of another table, unless many other tables were launched since.
     *
     * @param projectId the project of the table
     * @param tableId   the table a trace is restarted on
     * @return the input, or {@code null} when the table was last launched without one or not launched lately
     */
    public @Nullable String lastInputJson(ProjectId projectId, String tableId) {
        synchronized (launches) {
            return launches.get(new Launch(projectId, tableId));
        }
    }

    /** Remember the input JSON a fresh launch on a table was started with. */
    public void rememberInputJson(ProjectId projectId, String tableId, @Nullable String inputJson) {
        synchronized (launches) {
            launches.put(new Launch(projectId, tableId), inputJson);
        }
    }

    /** Register a new session, terminating any previous one. */
    public DebugSession start(DebugSession session) {
        touchTrees();
        reaper.register(session);
        var previous = ref.getAndSet(session);
        if (previous != null) {
            reaper.unregister(previous);
            previous.terminate();
        }
        return session;
    }

    /** The active session if it belongs to the given project, otherwise {@code null}. */
    public @Nullable DebugSession find(ProjectId projectId) {
        var session = ref.get();
        if (session == null || !session.getProjectId().equals(projectId)) {
            return null;
        }
        session.touch();
        touchTrees();
        return session;
    }

    /** Terminate and drop the active session. The kept tree stays. */
    public void clear() {
        var session = ref.getAndSet(null);
        if (session != null) {
            end(session);
        }
    }

    /**
     * Terminate and drop the active session of the given project. The kept trees stay.
     *
     * <p>A session of another project, or one started meanwhile, is left running.
     *
     * @return {@code false} when a session is left running, {@code true} otherwise
     */
    public boolean clear(ProjectId projectId) {
        var session = ref.get();
        if (session == null) {
            return true;
        }
        if (!session.getProjectId().equals(projectId) || !ref.compareAndSet(session, null)) {
            return false;
        }
        end(session);
        return true;
    }

    /**
     * Terminate and drop the given session if it is still the active one. A session started meanwhile is left
     * running.
     */
    public void clear(DebugSession session) {
        if (ref.compareAndSet(session, null)) {
            end(session);
        }
    }

    private void end(DebugSession session) {
        reaper.unregister(session);
        session.terminate();
    }

    /** Keep the executed tree of a finished business-view run. */
    public synchronized void keepTree(TraceTreeSnapshot snapshot) {
        trees.values().removeIf(TraceTreeSnapshot::isReleased);
        release(trees.put(snapshot.getRunId(), snapshot));
        reaper.register(snapshot);
    }

    /**
     * The kept tree, if it was recorded by the given run of the given project and is not released yet, otherwise
     * {@code null}.
     */
    public synchronized @Nullable CallNode tree(ProjectId projectId, String runId) {
        var snapshot = trees.get(runId);
        return snapshot == null ? null : snapshot.tree(projectId);
    }

    /** Release the kept tree of the given run. */
    public synchronized void releaseTree(String runId) {
        release(trees.remove(runId));
    }

    /** Release every kept tree. */
    public synchronized void releaseTrees() {
        trees.values().forEach(this::release);
        trees.clear();
    }

    /** The client is at work: its trees are not idle, though no branch of them is read. */
    private synchronized void touchTrees() {
        trees.values().forEach(TraceTreeSnapshot::touch);
    }

    private void release(@Nullable TraceTreeSnapshot snapshot) {
        if (snapshot != null) {
            reaper.unregister(snapshot);
            snapshot.release();
        }
    }

    public Set<String> breakpoints() {
        return breakpoints;
    }

    /** Replace the breakpoint set and apply it to the running session, if any. */
    public void setBreakpoints(Collection<String> uris) {
        var replaced = Set.copyOf(uris);
        breakpoints = replaced;
        var session = ref.get();
        if (session != null) {
            session.getDebugger().setBreakpoints(replaced);
        }
    }

    public Set<String> watches() {
        return watches;
    }

    /**
     * Replace the watch set and apply it to the running session, if any, so a cell added mid-debug is
     * captured as stepping reaches it. It cannot recover executions that already happened; a fresh start
     * captures from the beginning of the run.
     */
    public void setWatches(Collection<String> cells) {
        var replaced = Set.copyOf(cells);
        watches = replaced;
        var session = ref.get();
        if (session != null) {
            session.getDebugger().setWatches(replaced);
        }
    }

    @EventListener
    public void onWorkspaceReset(WorkspaceResetEvent event) {
        try {
            clear();
            releaseTrees();
        } catch (Exception e) {
            log.warn("Failed to clear debug session on workspace reset", e);
        }
    }

    @PreDestroy
    public void onDestroy() {
        try {
            clear();
            releaseTrees();
        } catch (Exception e) {
            log.warn("Failed to clear debug session on destroy", e);
        }
    }
}
