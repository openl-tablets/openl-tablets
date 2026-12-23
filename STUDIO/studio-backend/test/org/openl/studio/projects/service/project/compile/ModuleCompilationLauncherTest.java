package org.openl.studio.projects.service.project.compile;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.concurrent.Executor;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import org.openl.rules.ui.WebStudio;
import org.openl.rules.workspace.ProjectId;

/** How the compilation of a module leaves the request that asked for it. */
class ModuleCompilationLauncherTest {

    private static final ProjectId PROJECT = ProjectId.of("4JS0S6HJWH6ZJ");

    private final WebStudio studio = mock(WebStudio.class);
    private final Executor executor = Runnable::run;
    private final ModuleCompilationLauncher launcher = new ModuleCompilationLauncher(executor);

    @Test
    void keepsAFailureToItself() {
        launcher.launch(studio, PROJECT, "Claims", () -> {
            throw new IllegalStateException("The workbook is broken");
        });

        assertDoesNotThrow(launched()::run);
    }

    private Runnable launched() {
        var work = ArgumentCaptor.forClass(Runnable.class);
        verify(studio).launchInTurn(eq(PROJECT), eq("Claims"), same(executor), work.capture());
        return work.getValue();
    }
}
