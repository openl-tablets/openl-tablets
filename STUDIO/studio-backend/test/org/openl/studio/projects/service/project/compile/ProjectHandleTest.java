package org.openl.studio.projects.service.project.compile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import org.junit.jupiter.api.Test;

import org.openl.rules.ui.ProjectModel;

/**
 * Verifies what a reader waiting for a compilation is answered with when the compilation does not run to its end.
 */
class ProjectHandleTest {

    private final ProjectModel model = mock(ProjectModel.class);

    @Test
    void answersWithWhatWasCompiledWhenTheReaderStoppedTheCompilation() {
        var cycle = new CompletableFuture<Void>();
        cycle.cancel(false);

        // The wait is over, and what the compilation built before it was stopped stays readable.
        assertSame(model, handle(cycle).awaitCompiled());
        // The same through the wrapper a compilation job puts around the cycle.
        assertSame(model, handle(cycle.whenComplete((ignored, error) -> { })).awaitCompiled());
    }

    @Test
    void tellsTheCallerWhenTheCompilationItselfFailed() {
        var cycle = new CompletableFuture<Void>();
        cycle.completeExceptionally(new IllegalStateException("module is broken"));

        var handle = handle(cycle);

        var failure = assertThrows(CompletionException.class, handle::awaitCompiled);

        assertEquals("module is broken", failure.getCause().getMessage());
    }

    @Test
    void waitsForTheCompilationThatTookThePlaceOfTheOneBefore() {
        // Another request opened a module meanwhile: the first compilation ends, and the next one is running
        var replaced = new RunningUntilJoined();
        var next = new RunningUntilJoined();
        var current = handle(next);
        var opened = new ArrayDeque<>(List.of(handle(replaced), current, current));

        assertSame(model, ProjectHandle.openCompiled(opened::remove));

        assertTrue(next.isDone());
        assertTrue(opened.isEmpty());
    }

    @Test
    void waitsForTheNextCompilationWhenTheOneBeforeWasStoppedBeforeTheWait() {
        var replaced = new CompletableFuture<Void>();
        replaced.cancel(false);
        var next = new RunningUntilJoined();
        var current = handle(next);
        var opened = new ArrayDeque<>(List.of(handle(replaced), current, current));

        assertSame(model, ProjectHandle.openCompiled(opened::remove));

        assertTrue(next.isDone());
        assertTrue(opened.isEmpty());
    }

    @Test
    void doesNotWaitAgainForACompilationTheReaderStopped() {
        var stopped = new CompletableFuture<Void>();
        stopped.cancel(false);
        var current = handle(stopped);
        var opened = new ArrayDeque<>(List.of(current, current));

        assertSame(model, ProjectHandle.openCompiled(opened::remove));

        assertTrue(opened.isEmpty());
    }

    /** A compilation that ends while a reader waits for it. */
    private static final class RunningUntilJoined extends CompletableFuture<Void> {

        @Override
        public Void join() {
            complete(null);
            return super.join();
        }
    }

    private ProjectHandle handle(CompletableFuture<Void> future) {
        var job = mock(CompilationJob.class);
        when(job.future()).thenReturn(future);
        return ProjectHandle.of(model, job);
    }
}
