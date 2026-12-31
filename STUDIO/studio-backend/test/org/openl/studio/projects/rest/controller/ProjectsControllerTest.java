package org.openl.studio.projects.rest.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.victools.jsonschema.generator.SchemaGenerator;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.util.LinkedMultiValueMap;

import org.openl.rules.common.ProjectException;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.repository.api.Page;
import org.openl.rules.repository.api.Pageable;
import org.openl.rules.table.IOpenLTable;
import org.openl.rules.testmethod.TestSuiteMethod;
import org.openl.rules.ui.ProjectModel;
import org.openl.rules.ui.WebStudio;
import org.openl.rules.ui.WorkbookWrites;
import org.openl.rules.workspace.ProjectIds;
import org.openl.rules.workspace.uw.UserWorkspace;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.ForbiddenException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.common.model.PageResponse;
import org.openl.studio.common.projection.FieldNode;
import org.openl.studio.common.projection.FieldProjectionSupport;
import org.openl.studio.projects.lock.ProjectEditAccess;
import org.openl.studio.projects.messaging.SocketProjectAllTestsExecutionProgressListenerFactory;
import org.openl.studio.projects.model.ModuleViewModel;
import org.openl.studio.projects.model.ProjectInclude;
import org.openl.studio.projects.model.ProjectStatusUpdateModel;
import org.openl.studio.projects.model.ProjectTypeKind;
import org.openl.studio.projects.model.ProjectTypeView;
import org.openl.studio.projects.model.ProjectViewModel;
import org.openl.studio.projects.model.PropertyDefinitionView;
import org.openl.studio.projects.model.PropertyValueView;
import org.openl.studio.projects.model.tables.CopyTableRequest;
import org.openl.studio.projects.model.tables.CreateNewTableRequest;
import org.openl.studio.projects.model.tables.RawTableSourceAction;
import org.openl.studio.projects.model.tables.RawTableView;
import org.openl.studio.projects.model.tables.SummaryTableView;
import org.openl.studio.projects.model.tables.TableInputView;
import org.openl.studio.projects.model.tables.TableKind;
import org.openl.studio.projects.model.tables.TablePropertiesView;
import org.openl.studio.projects.model.tables.TableSort;
import org.openl.studio.projects.model.tables.TestCaseView;
import org.openl.studio.projects.model.tables.UpdateTarget;
import org.openl.studio.projects.service.OpenedProjectService;
import org.openl.studio.projects.service.OpenedProjectServices;
import org.openl.studio.projects.service.ProjectCriteriaQuery;
import org.openl.studio.projects.service.ProjectMigrationService;
import org.openl.studio.projects.service.ProjectObjectMapperService;
import org.openl.studio.projects.service.ProjectTableCriteriaQuery;
import org.openl.studio.projects.service.ResultFormat;
import org.openl.studio.projects.service.WorkspaceProjectService;
import org.openl.studio.projects.service.WorkspaceProjectService.EditedTable;
import org.openl.studio.projects.service.WorkspaceProjectService.WrittenTable;
import org.openl.studio.projects.service.merge.ProjectsMergeConflictsSessionHolder;
import org.openl.studio.projects.service.modules.ModuleGraphService;
import org.openl.studio.projects.service.project.compile.ProjectHandle;
import org.openl.studio.projects.service.tables.TableInputService;
import org.openl.studio.projects.service.tables.graph.ProjectTablesGraphService;
import org.openl.studio.projects.service.tests.ExecutionTestsResultRegistry;
import org.openl.studio.projects.service.tests.ProjectTestsExecutionProgressListener;
import org.openl.studio.projects.service.tests.TestsExecutorService;
import org.openl.studio.repositories.service.ProjectRevisionService;
import org.openl.studio.repositories.service.RepositoryConfigService;

class ProjectsControllerTest {

    /** Stands in for the generator Spring hands the controller through its lookup methods. */
    private static final SchemaGenerator SCHEMA_GENERATOR = mock(SchemaGenerator.class);

    /** The service is told the includes and the fields the client asked for, so it builds no field left out. */
    @Test
    void getProjectPassesIncludesAndFieldsToService() {
        var projectService = mock(WorkspaceProjectService.class);
        var controller = controller(projectService);
        var project = mock(RulesProject.class);
        var expected = mock(ProjectViewModel.class);
        var includes = List.of(ProjectInclude.STATUS, ProjectInclude.DESCRIPTOR);
        var request = new MockHttpServletRequest();
        request.setParameter("fields", "compileStatus(compileState)");
        when(projectService.getProject(eq(project), eq(includes), any())).thenReturn(expected);

        var result = controller.getProject(project, includes, request);

        assertEquals(expected, result);
        var selection = ArgumentCaptor.forClass(FieldNode.class);
        verify(projectService).getProject(eq(project), eq(includes), selection.capture());
        assertTrue(selection.getValue().selects("compileStatus", "compileState"));
        assertFalse(selection.getValue().selects("usedBy"));
    }

    @Test
    void updateProjectStatusKeepsSaveRequestWithoutGeneratedComment() throws ProjectException {
        var projectService = mock(WorkspaceProjectService.class);
        var controller = controller(projectService);
        var project = mock(RulesProject.class);
        var request = ProjectStatusUpdateModel.builder()
                .save(true)
                .comment(" ")
                .build();

        controller.updateProjectStatus(project, request);

        var captor = ArgumentCaptor.forClass(ProjectStatusUpdateModel.class);
        verify(projectService).updateProjectStatus(eq(project), captor.capture());
        assertEquals(Boolean.TRUE, captor.getValue().save());
        assertNull(captor.getValue().comment());
    }

    @Test
    void deleteProjectDelegatesToHardDeleteService() {
        var projectService = mock(WorkspaceProjectService.class);
        var controller = controller(projectService);
        var project = mock(RulesProject.class);

        controller.deleteProject(project, "comment");

        verify(projectService).delete(project, "comment");
    }

    @Test
    void getProjectsFiltersByTheIdOfTheProjectTheyDependOn() {
        var projectService = mock(WorkspaceProjectService.class);
        var controller = controller(projectService);
        var dependency = ProjectIds.of("design", "Library");

        getProjectsDependingOn(controller, dependency.value());

        var captor = ArgumentCaptor.forClass(ProjectCriteriaQuery.class);
        verify(projectService).getProjects(captor.capture(), any());
        assertEquals(dependency, captor.getValue().dependsOn());
    }

    /** Only an id names the dependency: a project name or an id of an earlier OpenL Studio is a client error. */
    @Test
    void getProjectsRefusesADependencyNamedByAnythingButAnId() {
        var projectService = mock(WorkspaceProjectService.class);
        var controller = controller(projectService);

        for (var dependsOn : List.of("Library", "ZGVzaWduOkxpYnJhcnk")) {
            var error = assertThrows(BadRequestException.class, () -> getProjectsDependingOn(controller, dependsOn),
                    dependsOn);
            assertEquals("openl.error.400.projects.depends-on.invalid.message", error.getErrorCode(), dependsOn);
        }
        verify(projectService, never()).getProjects(any(), any());
    }

    private static void getProjectsDependingOn(ProjectsController controller, String dependsOn) {
        controller.getProjects(new LinkedMultiValueMap<>(), null, null, dependsOn, null, null, null, null, null,
                Pageable.unpaged(), new MockHttpServletRequest());
    }

    @Test
    void getModulesDelegatesToProjectService() {
        var projectService = mock(WorkspaceProjectService.class);
        var controller = controller(projectService);
        var project = mock(RulesProject.class);
        var expected = List.of(ModuleViewModel.module("Main", "rules/Main.xlsx"));
        when(projectService.getModules(project)).thenReturn(expected);

        assertEquals(expected, controller.getModules(project));
        verify(projectService).getModules(project);
    }

    @Test
    void getModuleSheetsDelegatesToProjectService() {
        var projectService = mock(WorkspaceProjectService.class);
        var controller = controller(projectService);
        var project = mock(RulesProject.class);
        when(projectService.getModuleSheets(project, "Main")).thenReturn(List.of("Rules", "Data"));

        assertEquals(List.of("Rules", "Data"), controller.getModuleSheets(project, "Main"));
        verify(projectService).getModuleSheets(project, "Main");
    }

    @Test
    void getTypesDelegatesToProjectService() {
        var projectService = mock(WorkspaceProjectService.class);
        var controller = controller(projectService);
        var project = mock(RulesProject.class);
        var expected = List.of(new ProjectTypeView("Country", ProjectTypeKind.VOCABULARY, "Provider", "ID", "Main",
                List.of(), List.of("US", "CA")));
        when(projectService.getTypes(project)).thenReturn(expected);

        assertEquals(expected, controller.getTypes(project));
        verify(projectService).getTypes(project);
    }

    @Test
    void getPropertiesAnswersForTheProject() {
        var projectService = mock(WorkspaceProjectService.class);
        var controller = controller(projectService);
        var project = mock(RulesProject.class);
        var expected = List.of(new PropertyDefinitionView("state", "US States", "Business Dimension", "enum", true,
                true, null, null, List.of(new PropertyValueView("AL", "Alabama"))));
        when(projectService.getProperties(project, "Rules")).thenReturn(expected);

        assertEquals(expected, controller.getProperties(project, "Rules"));
        verify(projectService).getProperties(project, "Rules");
    }

    @Test
    void createNewTableReadsTheResponseByTheWrittenTableId() throws ProjectException {
        var projectService = mock(WorkspaceProjectService.class);
        var controller = controller(projectService);
        var project = mock(RulesProject.class);
        var table = RawTableView.builder()
                .kind(TableKind.CONSTANTS)
                .name("Constants")
                .source(List.of())
                .build();
        var request = new CreateNewTableRequest("Main", "Rules", null, table, null);
        var expected = SummaryTableView.builder()
                .id("created-id")
                .tableType("RawSource")
                .kind(TableKind.CONSTANTS)
                .name("Constants")
                .build();
        when(projectService.createNewTable(project, request)).thenReturn("created-id");
        when(projectService.getCreatedTable(project, "Main", "created-id", "Constants")).thenReturn(expected);

        var created = controller.createNewTable(project, request);

        assertEquals(expected, created);
        verify(projectService).getCreatedTable(project, "Main", "created-id", "Constants");
    }

    @Test
    void createNewTableAnswersAConflictForATableNotFoundAfterTheWrite() throws ProjectException {
        var projectService = mock(WorkspaceProjectService.class);
        var controller = controller(projectService);
        var project = mock(RulesProject.class);
        var table = RawTableView.builder().kind(TableKind.CONSTANTS).name("Constants").source(List.of()).build();
        var request = new CreateNewTableRequest("Main", "Rules", null, table, null);
        when(projectService.createNewTable(project, request)).thenReturn("created-id");

        var refused = assertThrows(ConflictException.class, () -> controller.createNewTable(project, request));

        // Never an empty answer: the table may be there, and the caller is told to look before writing it again
        assertEquals("openl.error.409.table.created.not-found.message", refused.getErrorCode());
    }

    @Test
    void copyTableReadsTheResponseByTheCopyName() throws ProjectException {
        var projectService = mock(WorkspaceProjectService.class);
        var controller = controller(projectService);
        var project = mock(RulesProject.class);
        var request = new CopyTableRequest("Main", "Rules", null, "GreetingCopy", null);
        var expected = SummaryTableView.builder()
                .id("copy-id")
                .tableType("Rules")
                .kind(TableKind.RULES)
                .name("GreetingCopy")
                .build();
        when(projectService.copyTable(project, "source-id", request))
                .thenReturn(new WrittenTable("copy-id", "GreetingCopy"));
        when(projectService.getCreatedTable(project, "Main", "copy-id", "GreetingCopy")).thenReturn(expected);

        var copied = controller.copyTable(project, "source-id", request);

        assertEquals(expected, copied);
        verify(projectService).copyTable(project, "source-id", request);
        // The id the copy returns is read back, not the source name a same-named copy would collide on.
        verify(projectService).getCreatedTable(project, "Main", "copy-id", "GreetingCopy");
    }

    /** A copy into a new module, left without a name, is read back by the name its header gives it. */
    @Test
    void anUnnamedCopyIsReadBackByTheNameOfItsHeader() throws ProjectException {
        var projectService = mock(WorkspaceProjectService.class);
        var controller = controller(projectService);
        var project = mock(RulesProject.class);
        var request = new CopyTableRequest("Checks", null, "rules/Checks.xlsx", null, null);
        var expected = SummaryTableView.builder().tableType("Test").kind(TableKind.TEST).name("hello").build();
        when(projectService.copyTable(project, "source-id", request)).thenReturn(new WrittenTable(null, "hello"));
        when(projectService.getCreatedTable(project, "Checks", null, "hello")).thenReturn(expected);

        assertEquals(expected, controller.copyTable(project, "source-id", request));
    }

    @Test
    void getTablePropertiesDelegatesToProjectService() {
        var projectService = mock(WorkspaceProjectService.class);
        var controller = controller(projectService);
        var project = mock(RulesProject.class);
        var expected = new TablePropertiesView("Greeting", TableKind.RULES, List.of(), null);
        when(projectService.getTableProperties(project, "table-id")).thenReturn(expected);

        assertEquals(expected, controller.getTableProperties(project, "table-id"));
        verify(projectService).getTableProperties(project, "table-id");
    }

    @Test
    void getTablesCarriesWhatTheTreeAsksForToTheQuery() {
        var projectService = mock(WorkspaceProjectService.class);
        var controller = controller(projectService);
        var project = mock(RulesProject.class);
        var page = Pageable.unpaged();
        var query = ArgumentCaptor.forClass(ProjectTableCriteriaQuery.class);

        controller.getTables(project, Map.of(), null, null, "Main", null, null, null, true, TableSort.POSITION,
                null, page);
        controller.getTables(project, Map.of(), null, null, "Main", null, null, null, false, TableSort.NAME, null,
                page);

        verify(projectService, times(2)).getTables(eq(project), query.capture(), eq(page));
        // The tree asks for the free-form tables and for the order the module is written in; a reader looking
        // for one table asks for neither, and is answered the way the list always was.
        assertTrue(query.getAllValues().getFirst().isIncludeOther());
        assertEquals(TableSort.POSITION, query.getAllValues().getFirst().getSort());
        assertFalse(query.getAllValues().get(1).isIncludeOther());
        assertEquals(TableSort.NAME, query.getAllValues().get(1).getSort());
    }

    /** A read tells the version of the table, and a write names it back: the service compares it. */
    @Test
    void aTableReadTellsItsVersionAndAWriteNamesItBack() {
        var projectService = mock(WorkspaceProjectService.class);
        var controller = controller(projectService, mock(WebStudio.class));
        var project = mock(RulesProject.class);
        var view = mock(RawTableView.class);
        view.version = "v1";
        when(projectService.getTable(project, "table-id", "Main")).thenReturn(view);
        var response = new MockHttpServletResponse();

        controller.getTable(project, "table-id", false, null, null, false, false, false, "Main", false, response);

        assertEquals("\"v1\"", response.getHeader(HttpHeaders.ETAG));
        var action = new RawTableSourceAction.Update(new UpdateTarget.Cell(1, 1, "Buenos Dias"));
        when(projectService.editTableSource(eq(project), eq("table-id"), anyList(), eq("Main"), eq("v1")))
                .thenReturn(new EditedTable("table-id", false));
        controller.editTableSource(project, "table-id", action, "Main", "\"v1\"");
        verify(projectService).editTableSource(eq(project), eq("table-id"), anyList(), eq("Main"), eq("v1"));
    }

    @Test
    void writingATableCompilesThatModuleAloneRatherThanResettingTheSession() {
        var projectService = mock(WorkspaceProjectService.class);
        var webStudio = mock(WebStudio.class);
        var controller = controller(projectService, webStudio);
        var project = mock(RulesProject.class);
        var action = new RawTableSourceAction.Update(new UpdateTarget.Cell(1, 1, "Buenos Dias"));
        when(projectService.editTableSource(eq(project), eq("table-id"), anyList(), eq("Main"), isNull()))
                .thenReturn(new EditedTable("table-id", false));

        var writes = new WorkbookWrites();
        when(webStudio.getWorkbookWrites()).thenReturn(writes);
        var recompiledWhileWriting = new AtomicBoolean();
        doAnswer(invocation -> {
            // Another thread of the session can take the lock only once the write and its recompile are done
            var other = CompletableFuture.supplyAsync(() -> writes.writing(() -> true));
            try {
                other.get(1, TimeUnit.SECONDS);
            } catch (TimeoutException held) {
                recompiledWhileWriting.set(true);
            }
            return null;
        }).when(webStudio).recompileCurrentModule();

        controller.editTableSource(project, "table-id", action, "Main", null);

        assertTrue(recompiledWhileWriting.get(), "the module was marked for compiling after the write let go");
        // A write touches one module's workbook. Resetting the session would drop every module compiled from
        // the workspace and read all of it again, which costs a minute for one changed cell.
        verify(webStudio).recompileCurrentModule();
        verify(webStudio, never()).reset(any());
    }

    @Test
    void aRefusedWriteLeavesWhatTheSessionCompiledAlone() {
        var projectService = mock(WorkspaceProjectService.class);
        var webStudio = mock(WebStudio.class);
        var controller = controller(projectService, webStudio);
        var project = mock(RulesProject.class);
        var action = new RawTableSourceAction.Update(new UpdateTarget.Cell(99999, 1, "Buenos Dias"));
        when(projectService.editTableSource(eq(project), eq("table-id"), anyList(), eq("Main"), isNull()))
                .thenThrow(new BadRequestException("table.action.position.invalid.message"));

        assertThrows(BadRequestException.class,
                () -> controller.editTableSource(project, "table-id", action, "Main", null));

        // Nothing was written, so nothing has to be compiled again: asking for it would throw away a module
        // the session had compiled, and the next read would wait for it to be built from the workbook afresh.
        verify(webStudio, never()).recompileCurrentModule();
        verify(webStudio, never()).reset(any());
    }

    @Test
    void creatingATableInAModuleOfItsOwnReadsTheProjectAgain() throws Exception {
        var projectService = mock(WorkspaceProjectService.class);
        var webStudio = mock(WebStudio.class);
        var controller = controller(projectService, webStudio);
        var project = mock(RulesProject.class);
        var table = RawTableView.builder().tableType("RawSource").name("Constants").source(List.of()).build();
        // A module path rather than a module name: the table goes into a module the project did not have, and
        // the service says so by answering with no identifier.
        var request = new CreateNewTableRequest(null, "Rules", "rules/New.xlsx", table, null);
        when(projectService.createNewTable(project, request)).thenReturn(null);
        when(projectService.getCreatedTable(project, null, null, "Constants"))
                .thenReturn(SummaryTableView.builder().name("Constants").build());

        controller.createNewTable(project, request);

        verify(webStudio).reset(any());
        verify(webStudio, never()).recompileCurrentModule();
    }

    @Test
    void creatingATableInAModuleTheProjectHasCompilesThatModuleAlone() throws Exception {
        var projectService = mock(WorkspaceProjectService.class);
        var webStudio = mock(WebStudio.class);
        var controller = controller(projectService, webStudio);
        var project = mock(RulesProject.class);
        var table = RawTableView.builder().tableType("RawSource").name("Constants").source(List.of()).build();
        var request = new CreateNewTableRequest("Main", "Rules", null, table, null);
        when(projectService.createNewTable(project, request)).thenReturn("created-id");
        when(projectService.getCreatedTable(project, "Main", "created-id", "Constants"))
                .thenReturn(SummaryTableView.builder().id("created-id").build());

        controller.createNewTable(project, request);

        // Verify on Edit is off for the mock, and the module is compiled all the same: the new table is found
        // only in what the compiler made of it.
        verify(webStudio).rebuildCurrentModule();
        verify(webStudio, never()).recompileCurrentModule();
        verify(webStudio, never()).reset(any());
    }

    @Test
    void aCopyIsCompiledWithItsModuleEvenWithVerifyOnEditOff() throws Exception {
        var projectService = mock(WorkspaceProjectService.class);
        var webStudio = mock(WebStudio.class);
        when(webStudio.isAutoCompile()).thenReturn(false);
        var controller = controller(projectService, webStudio);
        var project = mock(RulesProject.class);
        var request = new CopyTableRequest("Main", "Rules", null, "GreetingCopy", null);
        var expected = SummaryTableView.builder().id("copy-id").name("GreetingCopy").build();
        when(projectService.copyTable(project, "source-id", request))
                .thenReturn(new WrittenTable("copy-id", "GreetingCopy"));
        when(projectService.getCreatedTable(project, "Main", "copy-id", "GreetingCopy")).thenReturn(expected);

        assertEquals(expected, controller.copyTable(project, "source-id", request));

        // Left waiting for Verify, the copy would not be found: answered as a conflict, it was copied again on retry.
        verify(webStudio).rebuildCurrentModule();
        verify(webStudio, never()).recompileCurrentModule();
    }

    @Test
    void puttingATableDownNeitherBreaksALockNorResetsTheSession() throws Exception {
        var projectService = mock(WorkspaceProjectService.class);
        var webStudio = mock(WebStudio.class);
        var controller = controller(projectService, webStudio);
        var project = mock(RulesProject.class);

        controller.stopEditingTable(project, "table-1");

        // The editor closes on every table the reader leaves, including one it was refused a moment ago. That
        // must reach neither the lock of the user holding the project nor the session's compiled state.
        verify(projectService).stopEditing(project);
        verify(projectService, never()).unlockProject(project);
        verify(webStudio, never()).reset(any());
    }

    @Test
    void changingTheProjectItselfStillResetsTheSession() {
        var projectService = mock(WorkspaceProjectService.class);
        var webStudio = mock(WebStudio.class);
        var controller = controller(projectService, webStudio);
        var project = mock(RulesProject.class);

        controller.unlockProject(project);

        verify(projectService).unlockProject(project);
        verify(webStudio).reset(any());
        verify(webStudio, never()).recompileCurrentModule();
    }

    /** The other project of the session goes on: a write that is refused neither waits for it nor stops its tests. */
    @Test
    void aRefusedWriteTakesNoTurnOfTheProject() {
        var projectService = mock(WorkspaceProjectService.class);
        var webStudio = mock(WebStudio.class);
        var access = mock(ProjectEditAccess.class);
        var project = mock(RulesProject.class);
        doThrow(new ForbiddenException("default.message")).when(access).requireMayEdit(project);
        var controller = controller(projectService, webStudio, OpenedProjectServices.of(webStudio, access));
        var action = new RawTableSourceAction.Update(new UpdateTarget.Cell(1, 1, "Buenos Dias"));
        var copy = new CopyTableRequest("Main", "Rules", null, "GreetingCopy", null);

        assertThrows(ForbiddenException.class,
                () -> controller.editTableSource(project, "table-id", action, "Main", null));
        assertThrows(ForbiddenException.class, () -> controller.copyTable(project, "table-id", copy));

        verify(webStudio, never()).takeTurn(any());
        verifyNoInteractions(projectService);
    }

    private static ProjectsController controller(WorkspaceProjectService projectService, WebStudio webStudio) {
        return controller(projectService, webStudio, OpenedProjectServices.of(webStudio));
    }

    private static ProjectsController controller(WorkspaceProjectService projectService,
                                                 WebStudio webStudio,
                                                 OpenedProjectService openedProjectService) {
        when(webStudio.getWorkbookWrites()).thenReturn(new WorkbookWrites());
        return new ProjectsController(
                projectService,
                openedProjectService,
                mock(TestsExecutorService.class),
                mock(ExecutionTestsResultRegistry.class),
                mock(SocketProjectAllTestsExecutionProgressListenerFactory.class),
                mock(ProjectObjectMapperService.class),
                mock(ProjectsMergeConflictsSessionHolder.class),
                mock(ProjectTablesGraphService.class),
                mock(ModuleGraphService.class),
                mock(RepositoryConfigService.class),
                mock(ProjectMigrationService.class),
                mock(ProjectRevisionService.class),
                mock(TableInputService.class),
                new FieldProjectionSupport()) {
            @Override
            public WebStudio getWebStudio() {
                return webStudio;
            }
        };
    }

    private static ProjectsController controller(WorkspaceProjectService projectService) {
        return controller(projectService, mock(TableInputService.class), mock(ProjectObjectMapperService.class));
    }

    private static ProjectsController controller(WorkspaceProjectService projectService,
                                                 ExecutionTestsResultRegistry testsResultRegistry,
                                                 SocketProjectAllTestsExecutionProgressListenerFactory listeners) {
        return controller(projectService, mock(TestsExecutorService.class), testsResultRegistry, listeners);
    }

    private static ProjectsController controller(WorkspaceProjectService projectService,
                                                 TestsExecutorService testsExecutorService,
                                                 ExecutionTestsResultRegistry testsResultRegistry,
                                                 SocketProjectAllTestsExecutionProgressListenerFactory listeners) {
        var objectMapperService = mock(ProjectObjectMapperService.class);
        when(objectMapperService.currentFormat()).thenReturn(new ResultFormat(new ObjectMapper(), null));
        return controller(projectService, mock(TableInputService.class),
                objectMapperService, testsExecutorService, testsResultRegistry, listeners);
    }

    private static ProjectsController controller(WorkspaceProjectService projectService,
                                                 TableInputService tableInputService,
                                                 ProjectObjectMapperService objectMapperService) {
        return controller(projectService, tableInputService, objectMapperService,
                mock(TestsExecutorService.class), mock(ExecutionTestsResultRegistry.class),
                mock(SocketProjectAllTestsExecutionProgressListenerFactory.class));
    }

    private static ProjectsController controller(WorkspaceProjectService projectService,
                                                 TableInputService tableInputService,
                                                 ProjectObjectMapperService objectMapperService,
                                                 TestsExecutorService testsExecutorService,
                                                 ExecutionTestsResultRegistry testsResultRegistry,
                                                 SocketProjectAllTestsExecutionProgressListenerFactory listeners) {
        var webStudio = mock(WebStudio.class);
        when(webStudio.getWorkbookWrites()).thenReturn(new WorkbookWrites());
        return new ProjectsController(
                projectService,
                OpenedProjectServices.of(webStudio),
                testsExecutorService,
                testsResultRegistry,
                listeners,
                objectMapperService,
                mock(ProjectsMergeConflictsSessionHolder.class),
                mock(ProjectTablesGraphService.class),
                mock(ModuleGraphService.class),
                mock(RepositoryConfigService.class),
                mock(ProjectMigrationService.class),
                mock(ProjectRevisionService.class),
                tableInputService,
                new FieldProjectionSupport()) {
            @Override
            public WebStudio getWebStudio() {
                return webStudio;
            }

            @Override
            protected SchemaGenerator getSchemaGenerator(ObjectMapper objectMapper) {
                return SCHEMA_GENERATOR;
            }

            @Override
            protected SchemaGenerator getInputSchemaGenerator(ObjectMapper objectMapper) {
                return SCHEMA_GENERATOR;
            }
        };
    }

    @Test
    void getTableInputDescribesTheCompiledTableThroughTheService() {
        var projectService = mock(WorkspaceProjectService.class);
        var tableInputService = mock(TableInputService.class);
        var objectMapperService = mock(ProjectObjectMapperService.class);
        var controller = controller(projectService, tableInputService,
                objectMapperService);
        var project = mock(RulesProject.class);
        var handle = mock(ProjectHandle.class);
        var model = mock(ProjectModel.class);
        var table = mock(IOpenLTable.class);
        var objectMapper = new ObjectMapper();
        var expected = TableInputView.builder().name("Premium").build();
        when(projectService.openProject(project, "Main")).thenReturn(handle);
        when(handle.awaitCompiled()).thenReturn(model);
        when(model.getTableById("t1")).thenReturn(table);
        when(objectMapperService.createObjectMapper()).thenReturn(objectMapper);
        when(tableInputService.describe(model, table, true, objectMapper, SCHEMA_GENERATOR)).thenReturn(expected);

        assertEquals(expected, controller.getTableInput(project, "t1", "Main"));
    }

    @Test
    void getTableInputReadsTheWholeProjectWhenTheModuleIsBlank() {
        var projectService = mock(WorkspaceProjectService.class);
        var tableInputService = mock(TableInputService.class);
        var objectMapperService = mock(ProjectObjectMapperService.class);
        var controller = controller(projectService, tableInputService,
                objectMapperService);
        var project = mock(RulesProject.class);
        var handle = mock(ProjectHandle.class);
        var model = mock(ProjectModel.class);
        var table = mock(IOpenLTable.class);
        var objectMapper = new ObjectMapper();
        var expected = TableInputView.builder().name("Premium").build();
        // A blank module means the whole project, not a module named "", which would fail to resolve.
        when(projectService.openProject(project, null)).thenReturn(handle);
        when(handle.awaitCompiled()).thenReturn(model);
        when(model.getTableById("t1")).thenReturn(table);
        when(objectMapperService.createObjectMapper()).thenReturn(objectMapper);
        when(tableInputService.describe(model, table, false, objectMapper, SCHEMA_GENERATOR)).thenReturn(expected);

        assertEquals(expected, controller.getTableInput(project, "t1", "  "));
    }

    @Test
    void getTableInputCasesListsThePageThroughTheService() {
        var projectService = mock(WorkspaceProjectService.class);
        var tableInputService = mock(TableInputService.class);
        var objectMapperService = mock(ProjectObjectMapperService.class);
        var controller = controller(projectService, tableInputService,
                objectMapperService);
        var project = mock(RulesProject.class);
        var handle = mock(ProjectHandle.class);
        var model = mock(ProjectModel.class);
        var table = mock(IOpenLTable.class);
        var objectMapper = new ObjectMapper();
        var page = Page.of(1, 25);
        var expected = PageResponse.of(List.of(TestCaseView.builder().id("7").build()), page, 30L);
        when(projectService.openProject(project, null)).thenReturn(handle);
        when(handle.awaitCompiled()).thenReturn(model);
        when(model.getTableById("t1")).thenReturn(table);
        when(objectMapperService.createObjectMapper()).thenReturn(objectMapper);
        when(tableInputService.listTestCases(model, table, false, page, objectMapper, SCHEMA_GENERATOR)).thenReturn(expected);

        assertEquals(expected, controller.getTableInputCases(project, "t1", null, page));
    }

    @Test
    void getTableInputCaseDescribesTheCaseThroughTheService() {
        var projectService = mock(WorkspaceProjectService.class);
        var tableInputService = mock(TableInputService.class);
        var objectMapperService = mock(ProjectObjectMapperService.class);
        var controller = controller(projectService, tableInputService,
                objectMapperService);
        var project = mock(RulesProject.class);
        var handle = mock(ProjectHandle.class);
        var model = mock(ProjectModel.class);
        var table = mock(IOpenLTable.class);
        var objectMapper = new ObjectMapper();
        var expected = TestCaseView.builder().id("7").build();
        when(projectService.openProject(project, null)).thenReturn(handle);
        when(handle.awaitCompiled()).thenReturn(model);
        when(model.getTableById("t1")).thenReturn(table);
        when(objectMapperService.createObjectMapper()).thenReturn(objectMapper);
        when(tableInputService.describeTestCase(model, table, false, "7", objectMapper, SCHEMA_GENERATOR)).thenReturn(expected);

        assertEquals(expected, controller.getTableInputCase(project, "t1", "7", null));
    }

    @Test
    void getTableInputCaseRejectsUnknownTable() {
        var projectService = mock(WorkspaceProjectService.class);
        var controller = controller(projectService);
        var project = mock(RulesProject.class);
        var handle = mock(ProjectHandle.class);
        var model = mock(ProjectModel.class);
        when(projectService.openProject(project, null)).thenReturn(handle);
        when(handle.awaitCompiled()).thenReturn(model);
        when(model.getTableById("missing")).thenReturn(null);

        assertThrows(NotFoundException.class, () -> controller.getTableInputCase(project, "missing", "1", null));
    }

    /** The compiled model the service answers for a project opened without a module. */
    private static ProjectModel compiledModel(WorkspaceProjectService projectService, RulesProject project) {
        var handle = mock(ProjectHandle.class);
        var model = mock(ProjectModel.class);
        when(projectService.openProject(project, null)).thenReturn(handle);
        when(handle.awaitCompiled()).thenReturn(model);
        return model;
    }

    @Test
    void aRunRefusedForAnUnknownCaseCancelsNoRunAndAnnouncesNone() {
        var projectService = mock(WorkspaceProjectService.class);
        var testsResultRegistry = mock(ExecutionTestsResultRegistry.class);
        var listeners = mock(SocketProjectAllTestsExecutionProgressListenerFactory.class);
        var controller = controller(projectService, testsResultRegistry, listeners);
        var project = mock(RulesProject.class);
        var model = compiledModel(projectService, project);
        var table = mock(IOpenLTable.class);
        var method = mock(TestSuiteMethod.class);
        when(model.getTableById("t1")).thenReturn(table);
        when(table.getUri()).thenReturn("file.xlsx?sheet=Tests&range=A1:B2");
        when(model.getMethod("file.xlsx?sheet=Tests&range=A1:B2")).thenReturn(method);
        when(method.getIndices("9")).thenThrow(new IllegalArgumentException("Test case '9' is not found."));

        assertThrows(BadRequestException.class, () -> controller.runAllTests(project, null, "t1", "9"));

        // The run before it goes on, and no run is announced whose end nobody would hear.
        verify(testsResultRegistry, never()).cancelIfAny();
        verifyNoInteractions(listeners);
    }

    /**
     * A run table compiles to a test suite the way a test table does, so it is run as it stands: run through
     * the test tables that cover it, it would have nothing to show.
     */
    @Test
    void aRunTableIsRunAsItStandsRatherThanThroughTheTestsThatCoverIt() {
        var projectService = mock(WorkspaceProjectService.class);
        var testsExecutorService = mock(TestsExecutorService.class);
        var listeners = mock(SocketProjectAllTestsExecutionProgressListenerFactory.class);
        var controller = controller(projectService, testsExecutorService, mock(ExecutionTestsResultRegistry.class),
                listeners);
        var project = mock(RulesProject.class);
        when(project.getProjectId()).thenReturn(ProjectIds.of("design", "Runs"));
        var model = compiledModel(projectService, project);
        var table = mock(IOpenLTable.class);
        var method = mock(TestSuiteMethod.class);
        var userWorkspace = mock(UserWorkspace.class);
        var listener = mock(ProjectTestsExecutionProgressListener.class);
        when(model.getTableById("t1")).thenReturn(table);
        when(table.getUri()).thenReturn("file.xlsx?sheet=Runs&range=A1:B2");
        when(model.getMethod("file.xlsx?sheet=Runs&range=A1:B2")).thenReturn(method);
        when(projectService.getUserWorkspace()).thenReturn(userWorkspace);
        when(listeners.create(any(), any(), any(), any())).thenReturn(listener);

        controller.runAllTests(project, null, "t1", null);

        verify(testsExecutorService).runSingle(any(), eq(model), any(), eq(table), isNull(), eq(false));
        verify(testsExecutorService, never()).runAllForTable(any(), any(), any(), any(), anyBoolean());
    }

    @Test
    void aRunFromABlankModuleMeansTheWholeProject() {
        var projectService = mock(WorkspaceProjectService.class);
        var controller = controller(projectService, mock(ExecutionTestsResultRegistry.class),
                mock(SocketProjectAllTestsExecutionProgressListenerFactory.class));
        var project = mock(RulesProject.class);
        when(compiledModel(projectService, project).getTableById("missing")).thenReturn(null);

        // A blank module means the whole project, not a module named "", which would fail to resolve.
        assertThrows(NotFoundException.class, () -> controller.runAllTests(project, "  ", "missing", null));

        verify(projectService).openProject(project, null);
    }

    /** A run whose tables cannot be located fails before the run before it is stopped, which goes on. */
    @Test
    void aRunWhoseTablesCannotBeLocatedCancelsNoRun() {
        var projectService = mock(WorkspaceProjectService.class);
        var testsResultRegistry = mock(ExecutionTestsResultRegistry.class);
        var listeners = mock(SocketProjectAllTestsExecutionProgressListenerFactory.class);
        var controller = controller(projectService, testsResultRegistry, listeners);
        var project = mock(RulesProject.class);
        var model = compiledModel(projectService, project);
        when(model.getWebStudioWorkspaceDependencyManager()).thenThrow(new IllegalStateException("not compiled"));

        assertThrows(IllegalStateException.class, () -> controller.runAllTests(project, null, null, null));

        verify(testsResultRegistry, never()).cancelIfAny();
        verifyNoInteractions(listeners);
    }

    @Test
    void aRunOfAnUnknownTableCancelsNoRun() {
        var projectService = mock(WorkspaceProjectService.class);
        var testsResultRegistry = mock(ExecutionTestsResultRegistry.class);
        var listeners = mock(SocketProjectAllTestsExecutionProgressListenerFactory.class);
        var controller = controller(projectService, testsResultRegistry, listeners);
        var project = mock(RulesProject.class);
        when(compiledModel(projectService, project).getTableById("missing")).thenReturn(null);

        assertThrows(NotFoundException.class, () -> controller.runAllTests(project, null, "missing", null));

        verify(testsResultRegistry, never()).cancelIfAny();
        verifyNoInteractions(listeners);
    }

    @Test
    void getTableInputRejectsUnknownTable() {
        var projectService = mock(WorkspaceProjectService.class);
        var controller = controller(projectService);
        var project = mock(RulesProject.class);
        var handle = mock(ProjectHandle.class);
        var model = mock(ProjectModel.class);
        when(projectService.openProject(project, null)).thenReturn(handle);
        when(handle.awaitCompiled()).thenReturn(model);
        when(model.getTableById("missing")).thenReturn(null);

        assertThrows(NotFoundException.class, () -> controller.getTableInput(project, "missing", null));
    }
}
