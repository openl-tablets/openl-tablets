package org.openl.studio.projects.service.project.compile;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.rules.project.model.Module;
import org.openl.rules.ui.ProjectModel;
import org.openl.rules.ui.RegisteredCompilation;
import org.openl.rules.ui.WebStudio;
import org.openl.rules.workspace.ProjectId;
import org.openl.rules.workspace.ProjectIds;

class CompilationJobRegistryImplTest {

    private static final ProjectId PROJECT = ProjectIds.of("design", "Rating");

    private WebStudio webStudio;
    private CompilationJobRegistryImpl registry;

    @BeforeEach
    void setUp() {
        webStudio = mock(WebStudio.class);
        registry = new CompilationJobRegistryImpl(webStudio);

        when(webStudio.holdsProject(PROJECT, "main")).thenReturn(true);
        var module = mock(Module.class);
        when(webStudio.getCurrentModule()).thenReturn(module);

        var compilation = mock(RegisteredCompilation.class);
        when(compilation.future()).thenReturn(CompletableFuture.completedFuture(null));
        var model = mock(ProjectModel.class);
        when(model.getCurrentCompilation()).thenReturn(compilation);
        when(webStudio.getModel()).thenReturn(model);
    }

    @Test
    void acquiresAJobForAModelThatHoldsNoProject() {
        var compilation = mock(RegisteredCompilation.class);
        when(compilation.future()).thenReturn(CompletableFuture.completedFuture(null));
        var model = mock(ProjectModel.class);
        when(model.getCurrentCompilation()).thenReturn(compilation);

        assertNotNull(registry.acquire(PROJECT, model));
    }

    @Test
    void reportsWhatTheSessionIsCompilingWhenNothingHasChangedUnderIt() {
        assertTrue(registry.find(PROJECT, "main").isPresent());
    }

    /** The model is filled with the project being opened long before its compilation is registered. */
    @Test
    void reportsNothingOnceTheSessionOpensAnotherProject() {
        registry.acquire(PROJECT, webStudio.getModel());
        assertTrue(registry.find(PROJECT, "main").isPresent());

        when(webStudio.holdsProject(PROJECT, "main")).thenReturn(false);

        assertTrue(registry.find(PROJECT, "main").isEmpty());
    }

    @Test
    void reportsNothingWhileAWriteWaitsToBeCompiled() {
        // What the session compiled was worked out from the workbook as it stood before the write. Reporting it
        // would tell the reader the table they have just broken still compiles.
        when(webStudio.isAwaitingRecompile()).thenReturn(true);

        assertTrue(registry.find(PROJECT, "main").isEmpty());
    }
}
