package org.openl.studio.projects.service.project.compile;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;

import org.openl.rules.ui.ProjectModel;
import org.openl.studio.common.exception.ConflictException;

/**
 * Handle returned by {@code WorkspaceProjectService.openProject(...)}.
 *
 * <p>The handle exposes an immediately usable {@link ProjectModel} together with a
 * {@link CompilationJob} describing the asynchronous compilation lifecycle. The
 * underlying model is a single instance shared with the WebStudio session, so the
 * same {@link #project()} reference becomes the compiled model once
 * {@link CompilationJob#future()} completes successfully.
 *
 * @author Vladyslav Pikus
 */
public interface ProjectHandle {

    /**
     * Factory for the default handle implementation.
     */
    static ProjectHandle of(ProjectModel project, CompilationJob compilation) {
        return new ProjectHandleImpl(project, compilation);
    }

    /**
     * Project model available immediately, regardless of compilation state.
     */
    ProjectModel project();

    /**
     * Compilation job tracking the asynchronous compilation of {@link #project()}.
     */
    CompilationJob compilation();

    /**
     * Convenience: wait for the compilation to finish and return the (now
     * compiled) project model. Re-throws compilation failures wrapped in a
     * {@link CompletionException}.
     *
     * <p>A compilation the reader stopped counts as finished. What was compiled by then stays readable, and it
     * is the project status that says the rest was never built — a reader who ended the wait is not answered
     * with an error for every read afterwards.
     *
     * <p>A request that opens another module of the project ends the wait too, and the project can then be half
     * compiled. A reader that needs the whole project uses {@link #openCompiled(Supplier)}.
     *
     * <p>A compilation that another project of the session replaced does not count as finished: nothing of this project
     * is left to read.
     *
     * @throws ConflictException when a request opened another project meanwhile
     */
    default ProjectModel awaitCompiled() {
        var end = compilation().future();
        var studio = project().getStudio();
        if (studio == null || end.isDone()) {
            awaitEnd(end);
        } else {
            studio.awaitInTurn(() -> awaitEnd(end));
        }
        return project();
    }

    /**
     * Opens the project and waits until nothing of it is being compiled.
     *
     * <p>A request that opens another module of the project ends the compilation that {@link #awaitCompiled()} waits for,
     * and starts one of its own. That one is waited for too, so the project is not read half compiled. A compilation the
     * reader stopped is not started again.
     *
     * @param open opens the project, and answers its current compilation. It names no module, because two requests
     *             that name different modules restart the compilation of each other
     */
    static ProjectModel openCompiled(Supplier<ProjectHandle> open) {
        var handle = open.get();
        CompilationJob awaited;
        do {
            awaited = handle.compilation();
            handle.awaitCompiled();
            // The end of a compilation does not tell whether another one took its place
            handle = open.get();
        } while (handle.compilation() != awaited);
        return handle.project();
    }

    private static void awaitEnd(CompletableFuture<?> end) {
        try {
            end.join();
        } catch (CancellationException stopped) {
            // The reader asked for the wait to end; what was compiled by then is the answer.
        } catch (CompletionException failed) {
            if (!(failed.getCause() instanceof CancellationException)) {
                throw failed;
            }
        }
    }
}
