package org.openl.studio.audit.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.rules.workspace.dtr.ProjectsChangedOutside;

class ProjectsChangedOutsideAuditorTest {

    private static final ProjectsChangedOutside CHANGES = new ProjectsChangedOutside("design",
            List.of(new ProjectsChangedOutside.Project("proj-d", "delta/proj-d")),
            List.of());

    private final DesignTimeRepository designTimeRepository = mock(DesignTimeRepository.class);
    private final ProjectAuditor projectAuditor = mock(ProjectAuditor.class);

    @Test
    void listensToTheDesignRepositoryWhileTheApplicationRuns() {
        var recorder = Executors.newSingleThreadExecutor();
        var auditor = new ProjectsChangedOutsideAuditor(designTimeRepository, projectAuditor, recorder);

        auditor.register();
        auditor.unregister();

        verify(designTimeRepository).addListener(auditor);
        verify(designTimeRepository).removeListener(auditor);
        assertTrue(recorder.isShutdown(), "The thread recording the events ends with the application");
        // A change told after the application stopped is not recorded, and fails nothing
        auditor.onProjectsChangedOutside(CHANGES);
        verifyNoInteractions(projectAuditor);
    }

    /**
     * The projects changed outside are recorded on a thread of their own, not on the one of the scan, which may serve
     * a request. A re-read of the repository records nothing.
     */
    @Test
    void recordsTheProjectsChangedOutsideOnAThreadOfTheirOwn() throws Exception {
        var auditor = new ProjectsChangedOutsideAuditor(designTimeRepository, projectAuditor);
        var recordedOn = new CompletableFuture<Thread>();
        doAnswer(invocation -> recordedOn.complete(Thread.currentThread())).when(projectAuditor)
                .changedOutside(CHANGES);
        try {
            auditor.onRepositoryModified();
            verifyNoInteractions(projectAuditor);

            auditor.onProjectsChangedOutside(CHANGES);

            var thread = recordedOn.get(5, TimeUnit.SECONDS);
            assertTrue(thread.isVirtual());
            assertEquals("audit-projects-changed-outside", thread.getName());
            verify(projectAuditor).changedOutside(CHANGES);
        } finally {
            auditor.unregister();
        }
    }
}
