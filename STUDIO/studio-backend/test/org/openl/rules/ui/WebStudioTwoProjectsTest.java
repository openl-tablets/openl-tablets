package org.openl.rules.ui;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import org.openl.rules.common.ProjectException;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.project.resolving.ProjectResolver;
import org.openl.rules.webstudio.web.servlet.RulesUserSession;
import org.openl.rules.workspace.ProjectId;
import org.openl.studio.common.CurrentRequest;
import org.openl.types.IOpenMember;

/** What a session answers two requests that ask for two projects at the same time. */
@Timeout(60)
class WebStudioTwoProjectsTest {

    private static final String REPOSITORY = "design";
    private static final int ROUNDS = 20;

    @TempDir
    Path folder;

    @Test
    void answersEachRequestForTheProjectItNames() throws Exception {
        var studio = WebStudioMocks.studio(new ProjectModel(mock(WebStudio.class)));
        ReflectionTestUtils.setField(studio, "rulesUserSession", mock(RulesUserSession.class, RETURNS_DEEP_STUBS));
        doReturn(null).when(studio).getProject(any(), any());
        writeProject(studio, "Rating", "rate", "factor");
        writeProject(studio, "Offer", "offer");

        var ratings = new ArrayList<String>();
        var offers = new ArrayList<String>();
        var together = new CyclicBarrier(2);
        try (var requests = Executors.newFixedThreadPool(2)) {
            for (var round = 0; round < ROUNDS; round++) {
                var rating = requests.submit(tablesOf(studio, "Rating", together));
                var offer = requests.submit(tablesOf(studio, "Offer", together));
                ratings.add(rating.get(30, TimeUnit.SECONDS));
                offers.add(offer.get(30, TimeUnit.SECONDS));
            }
        }

        assertEquals(List.of("factor, rate"), ratings.stream().distinct().toList());
        assertEquals(List.of("offer"), offers.stream().distinct().toList());
    }

    /** A file uploaded into a project is compiled at once, though the tests of the project go on. */
    @Test
    void resetsAProjectWithoutWaitingForItsOwnExecution() throws Exception {
        var studio = WebStudioMocks.studio(new ProjectModel(mock(WebStudio.class)));
        ReflectionTestUtils.setField(studio, "rulesUserSession", mock(RulesUserSession.class, RETURNS_DEEP_STUBS));
        var rating = ProjectId.of("Rating");
        try (var requests = Executors.newSingleThreadExecutor()) {
            studio.inTurn(rating, () -> studio.keepTurnWhile(new CompletableFuture<>(), () -> {
            }));

            var reset = requests.submit(() -> studio.reset(rating));

            assertDoesNotThrow(() -> reset.get(5, TimeUnit.SECONDS));
        }
    }

    /** The save of a renamed project lets go of what is compiled, which may be another project that is being read. */
    @Test
    void savesARenamedProjectOnceTheRequestsOfAnotherOneHaveEnded() throws Exception {
        var model = mock(ProjectModel.class);
        var studio = WebStudioMocks.studio(model);
        ReflectionTestUtils.setField(studio, "rulesUserSession", mock(RulesUserSession.class, RETURNS_DEEP_STUBS));
        var renamed = mock(RulesProject.class, RETURNS_DEEP_STUBS);
        when(renamed.getProjectId()).thenReturn(ProjectId.of("Offer"));
        when(renamed.getName()).thenReturn("Offer");
        doReturn("Offer 2").when(studio).getLogicalName(renamed);
        var renaming = new CountDownLatch(1);
        when(renamed.getDesignRepository().supports().mappedFolders()).thenAnswer(asked -> {
            renaming.countDown();
            return false;
        });
        // The save stops after the step under test
        when(renamed.getArtefact(ProjectDescriptor.FILE_NAME)).thenThrow(new ProjectException("The end"));
        try (var requests = Executors.newSingleThreadExecutor()) {
            var save = new CompletableFuture<Void>();
            studio.inTurn(ProjectId.of("Rating"), () -> {
                requests.submit(() -> {
                    try {
                        studio.saveProject(renamed);
                        save.complete(null);
                    } catch (Exception e) {
                        save.completeExceptionally(e);
                    }
                });
                assertTrue(renaming.await(20, TimeUnit.SECONDS));
                verify(model, after(500).never()).clearModuleInfo();
            });

            assertThrows(ExecutionException.class, () -> save.get(20, TimeUnit.SECONDS));
            verify(model).clearModuleInfo();
        }
    }

    /** Reads the names of the tables of a project the way a request does: opens it, waits for it, and reads it. */
    private static Callable<String> tablesOf(WebStudio studio, String project, CyclicBarrier together) {
        return () -> CurrentRequest.during(() -> {
            together.await(20, TimeUnit.SECONDS);
            var opened = mock(RulesProject.class);
            when(opened.getProjectId()).thenReturn(ProjectId.of(project));
            studio.takeTurn(opened);
            studio.init(REPOSITORY, null, project, "Main");
            studio.awaitInTurn(() -> ProjectModelTestProjects.awaitCompiled(studio.getModel()));
            return studio.getModel()
                    .getAllTableSyntaxNodes()
                    .stream()
                    .map(TableSyntaxNode::getMember)
                    .map(IOpenMember::getName)
                    .distinct()
                    .sorted()
                    .collect(Collectors.joining(", "));
        });
    }

    private void writeProject(WebStudio studio, String name, String... methods) throws Exception {
        var project = Files.createDirectory(folder.resolve(name));
        var tables = new String[methods.length][][];
        for (var i = 0; i < methods.length; i++) {
            tables[i] = new String[][]{{"Method Double " + methods[i] + "()"}, {"return 1.5;"}};
        }
        ProjectModelTestProjects.writeModule(project, "Main", tables);
        doReturn(ProjectResolver.getInstance().resolve(project)).when(studio).getProjectByName(REPOSITORY, name);
    }
}
