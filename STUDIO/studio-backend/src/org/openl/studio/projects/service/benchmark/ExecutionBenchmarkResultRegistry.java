package org.openl.studio.projects.service.benchmark;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import org.openl.rules.workspace.ProjectId;
import org.openl.studio.common.exception.GoneException;
import org.openl.studio.projects.service.AbstractExecutionResultRegistry;
import org.openl.studio.projects.service.ResultFormat;
import org.openl.studio.session.ClientSessionScope;
import org.openl.util.RuntimeExceptionWrapper;

/**
 * Client-scoped registry of the benchmarks a user has taken.
 * <p>
 * At most one benchmark is kept at a time: starting another one abandons the one before it, and what an
 * abandoned benchmark measured is dropped when it ends. The measurements of every benchmark that ended are
 * kept, the newest first, so that they can be compared with each other.
 * </p>
 * <p>
 * The measurements belong to the project they were taken in, because a measurement is read together with the
 * table it was taken on. Another project has none of its own until a benchmark is taken there, which starts a
 * new list.
 * </p>
 */
@Component
@ClientSessionScope
public class ExecutionBenchmarkResultRegistry extends AbstractExecutionResultRegistry<List<BenchmarkMeasurement>> {

    private final List<BenchmarkMeasurement> measurements = new ArrayList<>();
    private @Nullable ProjectId measuredProject;
    private @Nullable CompletableFuture<List<BenchmarkMeasurement>> pending;

    /**
     * Register a new benchmark task; abandons the previous one if it is still running.
     *
     * @param projectId the project identifier
     * @param task      the benchmark execution future
     * @param format    how the project writes the results
     */
    public synchronized void setTask(ProjectId projectId, CompletableFuture<List<BenchmarkMeasurement>> task,
                                     ResultFormat format) {
        if (projectId.equals(measuredProject)) {
            // A benchmark that ended without being read keeps what it measured: the window compares every
            // measurement taken in the session, and this one is one of them.
            harvest(projectId);
        } else {
            measurements.clear();
            measuredProject = projectId;
        }
        pending = task;
        registerTask(projectId, task, format);
    }

    /**
     * The measurements taken in this session for the given project, the newest first.
     *
     * <p>A benchmark that has ended joins them the first time they are read, so that reading them again
     * reports the same rows. One that was abandoned adds nothing, and one that failed says why instead of
     * answering with the rows of the benchmarks before it.
     *
     * <p>A project that was never measured has no measurements, and reading it leaves the benchmark of
     * another project waiting to be read there.
     *
     * @param projectId the project identifier
     * @return the measurements of the project
     * @throws RuntimeException the reason the benchmark that has just ended failed
     */
    public synchronized List<BenchmarkMeasurement> collect(ProjectId projectId) {
        if (!projectId.equals(measuredProject)) {
            return List.of();
        }
        var failure = harvest(projectId);
        if (failure != null) {
            // A benchmark that could not be taken says why. The measurements of the ones before it are not
            // its result, and are there to be read again.
            throw RuntimeExceptionWrapper.wrap(failure);
        }
        return List.copyOf(measurements);
    }

    /**
     * The benchmarks of a project as they are at one moment.
     *
     * @param running whether a benchmark still goes on
     * @param taken   the measurements, with the format of the project; nothing while a benchmark goes on, or when the
     *                project has none
     */
    public record Benchmarks(boolean running, @Nullable Completed<List<BenchmarkMeasurement>> taken) {
    }

    /**
     * The benchmarks of the project, with the measurements as {@link #collect} gives them. All of it is read at once: a
     * benchmark of another project may replace them at any moment.
     *
     * @throws GoneException when the measurements were dropped, see {@link #refuseIfOutdated}
     */
    public synchronized Benchmarks getBenchmarks(ProjectId projectId) {
        refuseIfOutdated(projectId);
        if (hasTask(projectId) && !isDone(projectId)) {
            return new Benchmarks(true, null);
        }
        var measured = collect(projectId);
        var format = getFormat(projectId).orElse(null);
        return new Benchmarks(false, measured.isEmpty() || format == null ? null : new Completed<>(measured, format));
    }

    /**
     * Takes in what the benchmark that has ended measured.
     *
     * <p>A benchmark that is still going on is left alone. One that was abandoned measured nothing.
     *
     * @param projectId the project identifier
     * @return the reason the benchmark failed, or {@code null} when it did not
     */
    private @Nullable Throwable harvest(ProjectId projectId) {
        var task = pending;
        if (task == null || !task.isDone()) {
            return null;
        }
        pending = null;
        if (task.isCancelled()) {
            return null;
        }
        if (task.isCompletedExceptionally()) {
            return task.exceptionNow();
        }
        var taken = getResultIfDone(projectId);
        if (taken != null) {
            measurements.addAll(0, taken);
        }
        return null;
    }

    /**
     * Forget measurements of a project: the ones the identifiers name, or every one of them when no
     * identifier is given.
     *
     * <p>Forgetting all of them also abandons the benchmark that is still running there. Measurements of
     * another project are left alone.
     *
     * @param projectId the project identifier
     * @param ids       identifiers of the measurements to forget, empty for all of them
     */
    public synchronized void forget(ProjectId projectId, Collection<String> ids) {
        if (!projectId.equals(measuredProject)) {
            return;
        }
        if (ids.isEmpty()) {
            clear();
        } else {
            measurements.removeIf(measurement -> ids.contains(measurement.id()));
        }
    }

    /**
     * Stops the benchmark. The measurements taken before it are kept, as they are when the user stops it. Without any,
     * the project is told why it has none.
     */
    @Override
    protected synchronized void drop(CompletableFuture<List<BenchmarkMeasurement>> task) {
        if (measurements.isEmpty()) {
            super.drop(task);
        } else {
            task.cancel(true);
        }
    }

    /**
     * Forget every measurement, abandoning the benchmark that is still running.
     */
    @Override
    public synchronized void clear() {
        super.clear();
        pending = null;
        measurements.clear();
        measuredProject = null;
    }
}
