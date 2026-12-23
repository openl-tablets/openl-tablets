package org.openl.rules.ui;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;

import lombok.Locked;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.security.concurrent.DelegatingSecurityContextRunnable;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import org.openl.rules.workspace.ProjectId;
import org.openl.studio.audit.service.AuditClient;
import org.openl.studio.common.exception.ConflictException;

/**
 * Lets the requests of one client work with one project at a time.
 *
 * <p>A session holds one project open. A request takes a turn for its project and keeps the turn until it is answered.
 * Requests for the same project have their turns together. A request for another project waits until they end, so no
 * request reads a project that another request has replaced.
 *
 * <p>A turn that only waits for a compilation, or for an execution in the background, gives way once another project
 * has waited for {@link #DEFAULT_PATIENCE}. A request that gave way is refused, and an execution that gave way is
 * stopped. Neither is answered with a part of its project. A request that reads or writes its project never gives way.
 *
 * <p>A turn belongs to the thread that took it. It is taken before the {@link WorkbookWrites} of the session and
 * before any monitor of the session. A thread that waits for a turn while it holds one of them can stop the session.
 */
@Slf4j
@RequiredArgsConstructor
public class ProjectTurns {

    /** How long a compilation or an execution goes on while a request for another project waits. */
    static final Duration DEFAULT_PATIENCE = Duration.ofSeconds(10);

    /** How long launched work waits before it is offered again to an executor that refused it. */
    private static final Duration OFFERED_AGAIN_AFTER = Duration.ofSeconds(1);

    private static final String REQUEST_CALLBACK = ProjectTurns.class.getName();

    private final Duration patience;

    private final Lock lock = new ReentrantLock();
    private final Condition changed = lock.newCondition();
    /** The turns taken now, all for the project open. */
    private final Set<Turn> running = new HashSet<>();
    /** The projects that wait for a turn, one entry for each thread, in the order they were asked for. */
    private final List<ProjectId> waiting = new ArrayList<>();
    /** The work launched that no thread of its executor has taken up yet. */
    private final Set<Launch> pending = new HashSet<>();
    private @Nullable ProjectId open;
    /** Since when another project than the one open has waited, in nanoseconds. */
    private long otherWaitsSince;

    /** The turn of the current thread. */
    private final ThreadLocal<@Nullable Turn> own = new ThreadLocal<>();

    /**
     * Takes a turn for the project, and keeps it until the current request ends. A request with a turn for another
     * project ends that one first.
     *
     * <p>A thread that has no request and no turn takes none: work in the background runs in
     * {@link #during(ProjectId, Action)}.
     */
    public void take(ProjectId project) {
        var turn = own.get();
        var request = RequestContextHolder.getRequestAttributes();
        if (turn == null && request == null || turn != null && isFor(turn, project)) {
            return;
        }
        leave();
        begin(project);
        if (request != null) {
            request.registerDestructionCallback(REQUEST_CALLBACK, this::leave, RequestAttributes.SCOPE_REQUEST);
        }
    }

    /** Runs the action in the turn of the current thread, or in a turn for the project that ends with the action. */
    public <E extends Exception> void during(ProjectId project, Action<E> action) throws E {
        if (own.get() != null) {
            action.run();
            return;
        }
        begin(project);
        try {
            action.run();
        } finally {
            leave();
        }
    }

    /**
     * Runs the work on the executor in a turn for the project, and returns at once.
     *
     * <p>No thread of the executor waits for the turn: other clients may need the thread meanwhile. The turn can give
     * way until a thread takes the work up. That thread launches the work again then. An executor that has no room is
     * offered the work again later. The work is handed to the executor as the user and the client of the current request.
     *
     * @param name names the work, for {@link #cancelLaunched(ProjectId, String)}
     */
    @Locked("lock")
    public void launch(ProjectId project, String name, Executor executor, Runnable work) {
        var launch = new Launch(project, name, executor, work);
        pending.add(launch);
        handOver(launch);
    }

    /** Drops the launched work of the name that no thread has taken up yet. */
    @Locked("lock")
    public void cancelLaunched(ProjectId project, String name) {
        pending.removeIf(launch -> launch.project.equals(project) && launch.name.equals(name));
        changed.signalAll();
    }

    /** Drops all launched work that no thread has taken up yet. */
    @Locked("lock")
    public void cancelLaunched() {
        pending.clear();
        changed.signalAll();
    }

    private void handOver(Launch launch) {
        Thread.ofVirtual()
                .name("project-turn")
                .start(new DelegatingSecurityContextRunnable(AuditClient.carry(() -> {
                    Turn turn;
                    do {
                        turn = start(launch.project, () -> pending.contains(launch));
                    } while (turn != null && !offer(launch, turn));
                })));
    }

    /**
     * Offers the work to its executor.
     *
     * @return {@code false} when the executor has no room and the work is to be offered again
     */
    private boolean offer(Launch launch, Turn turn) {
        givesWay(turn, true);
        try {
            launch.executor.execute(() -> takeUp(launch, turn));
            return true;
        } catch (RejectedExecutionException e) {
            end(turn);
            log.debug("There is no room for the work on the project '{}' now.", launch.project, e);
        }
        try {
            Thread.sleep(OFFERED_AGAIN_AFTER);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            cancelLaunched(launch.project, launch.name);
        }
        return false;
    }

    /**
     * Does the work on a thread of its executor. Work whose turn gave way in the queue is launched again, unless it was
     * cancelled.
     */
    private void takeUp(Launch launch, Turn turn) {
        if (begins(launch, turn)) {
            own.set(turn);
            try {
                launch.work.run();
            } finally {
                leave();
            }
            return;
        }
        end(turn);
        handOver(launch);
    }

    @Locked("lock")
    private boolean begins(Launch launch, Turn turn) {
        if (turn.cut || !pending.remove(launch)) {
            return false;
        }
        turn.givesWay = false;
        return true;
    }

    /**
     * Waits for the project to be compiled. The turn of the current thread can give way meanwhile.
     *
     * @throws ConflictException when the turn gave way to another project
     */
    public void await(Runnable compiled) {
        var turn = own.get();
        if (turn == null) {
            compiled.run();
            return;
        }
        givesWay(turn, true);
        try {
            compiled.run();
        } finally {
            givesWay(turn, false);
        }
        if (isCut(turn)) {
            throw new ConflictException("project.replaced.message");
        }
    }

    /**
     * Keeps the project of the current turn open while an execution runs in the background. The execution can give way.
     *
     * @param execution the execution, started in the current turn
     * @param stop      stops the execution when it gives way. It runs on the thread of the other project, which may
     *                  have no request
     */
    @Locked("lock")
    public void keepWhile(CompletableFuture<?> execution, Runnable stop) {
        var turn = own.get();
        if (turn == null) {
            return;
        }
        var kept = new Turn(turn.project, stop);
        kept.givesWay = true;
        running.add(kept);
        execution.whenComplete((result, failure) -> end(kept));
    }

    private void begin(ProjectId project) {
        own.set(start(project, () -> true));
    }

    /**
     * Starts a turn for the project once it may start, and stops the executions that gave way to it.
     *
     * @param wanted tells, under the lock, whether the turn is still wanted
     * @return the turn, or {@code null} when it is not wanted any more
     */
    private @Nullable Turn start(ProjectId project, BooleanSupplier wanted) {
        // A request that gave way finds it out by itself
        var turn = new Turn(project, () -> {
        });
        // Stopped outside the lock: an execution ends its turn as it stops.
        var cut = awaitTurn(turn, wanted);
        if (cut == null) {
            return null;
        }
        cut.forEach(ProjectTurns::stop);
        return turn;
    }

    /** A failure to stop an execution is logged only: the turn has started, and somebody has to end it. */
    private static void stop(Turn cut) {
        try {
            cut.stop.run();
        } catch (RuntimeException e) {
            log.warn("Failed to stop an execution that gave way to another project.", e);
        }
    }

    private void leave() {
        var turn = own.get();
        if (turn != null) {
            own.remove();
            end(turn);
        }
    }

    /**
     * Waits until the turn may start, and starts it.
     *
     * @return the turns that gave way to it, or {@code null} when it did not start, as it is not wanted any more
     */
    @Locked("lock")
    // S899: why a wait ended does not matter, the loop looks at the turns again
    @SuppressWarnings({"java:S899", "java:S1168"})
    private @Nullable List<Turn> awaitTurn(Turn turn, BooleanSupplier wanted) {
        var project = turn.project;
        if (!project.equals(open) && firstOther() == null) {
            otherWaitsSince = System.nanoTime();
        }
        waiting.add(project);
        try {
            while (wanted.getAsBoolean() && !mayStart(project)) {
                changed.awaitNanos(untilNextCheck());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ConflictException("project.replaced.message");
        } finally {
            waiting.remove(project);
            changed.signalAll();
        }
        if (!wanted.getAsBoolean()) {
            return null;
        }
        if (project.equals(open)) {
            running.add(turn);
            return List.of();
        }
        var cut = List.copyOf(running);
        cut.forEach(other -> other.cut = true);
        running.clear();
        running.add(turn);
        open = project;
        otherWaitsSince = System.nanoTime();
        return cut;
    }

    /**
     * Whether a turn for the project may start. The project open takes in more turns until another project has waited
     * for its patience. After that, they wait in line too.
     */
    private boolean mayStart(ProjectId project) {
        if (project.equals(open)) {
            return firstOther() == null || patienceLeft() > 0;
        }
        return project.equals(firstOther())
                && (running.isEmpty() || patienceLeft() <= 0 && running.stream().allMatch(turn -> turn.givesWay));
    }

    private @Nullable ProjectId firstOther() {
        return waiting.stream().filter(project -> !project.equals(open)).findFirst().orElse(null);
    }

    private long patienceLeft() {
        return patience.toNanos() - (System.nanoTime() - otherWaitsSince);
    }

    /** How long to wait before a look at the turns again. Once the patience is over, only a change of them matters. */
    private long untilNextCheck() {
        var left = patienceLeft();
        return left > 0 ? left : Long.MAX_VALUE;
    }

    @Locked("lock")
    private void end(Turn turn) {
        running.remove(turn);
        if (running.isEmpty()) {
            open = null;
        }
        changed.signalAll();
    }

    @Locked("lock")
    private void givesWay(Turn turn, boolean givesWay) {
        turn.givesWay = givesWay;
        changed.signalAll();
    }

    @Locked("lock")
    private boolean isFor(Turn turn, ProjectId project) {
        return !turn.cut && turn.project.equals(project);
    }

    @Locked("lock")
    private boolean isCut(Turn turn) {
        return turn.cut;
    }

    /** Work done in a turn. */
    @FunctionalInterface
    public interface Action<E extends Exception> {
        void run() throws E;
    }

    /** Work launched on an executor. */
    @RequiredArgsConstructor
    private static final class Launch {
        private final ProjectId project;
        private final String name;
        private final Executor executor;
        private final Runnable work;
    }

    /** One request or one execution at work with a project. Its state is guarded by the lock. */
    @RequiredArgsConstructor
    private static final class Turn {
        private final ProjectId project;
        /** Stops the work when it gives way. */
        private final Runnable stop;
        private boolean givesWay;
        private boolean cut;
    }
}
