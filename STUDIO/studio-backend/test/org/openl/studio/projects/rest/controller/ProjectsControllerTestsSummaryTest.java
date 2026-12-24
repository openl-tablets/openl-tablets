package org.openl.studio.projects.rest.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.lang.ref.Reference;
import java.lang.ref.SoftReference;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.github.victools.jsonschema.generator.SchemaGenerator;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.WebDataBinder;

import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.repository.api.Page;
import org.openl.rules.repository.api.Pageable;
import org.openl.rules.table.properties.ITableProperties;
import org.openl.rules.testmethod.ITestUnit;
import org.openl.rules.testmethod.ParameterWithValueDeclaration;
import org.openl.rules.testmethod.TestDescription;
import org.openl.rules.testmethod.TestStatus;
import org.openl.rules.testmethod.TestSuite;
import org.openl.rules.testmethod.TestSuiteMethod;
import org.openl.rules.testmethod.TestUnitsResults;
import org.openl.rules.testmethod.result.ComparedResult;
import org.openl.rules.ui.ProjectModel;
import org.openl.rules.ui.WebStudio;
import org.openl.rules.workspace.ProjectId;
import org.openl.rules.workspace.ProjectIds;
import org.openl.rules.workspace.uw.UserWorkspace;
import org.openl.studio.common.exception.GoneException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.common.model.ResultNotReadyView;
import org.openl.studio.common.projection.FieldProjectionSupport;
import org.openl.studio.config.ObjectSchemaGeneratorConfiguration;
import org.openl.studio.projects.messaging.SocketProjectAllTestsExecutionProgressListenerFactory;
import org.openl.studio.projects.model.ValueLevel;
import org.openl.studio.projects.model.ValueLine;
import org.openl.studio.projects.model.tests.TestCaseExecutionResult;
import org.openl.studio.projects.model.tests.TestCaseValue;
import org.openl.studio.projects.model.tests.TestUnitExecutionResult;
import org.openl.studio.projects.model.tests.TestsExecutionSummary;
import org.openl.studio.projects.service.OpenedProjectService;
import org.openl.studio.projects.service.ProjectMigrationService;
import org.openl.studio.projects.service.ProjectObjectMapperService;
import org.openl.studio.projects.service.ResultFormat;
import org.openl.studio.projects.service.WorkspaceProjectService;
import org.openl.studio.projects.service.merge.ProjectsMergeConflictsSessionHolder;
import org.openl.studio.projects.service.modules.ModuleGraphService;
import org.openl.studio.projects.service.project.compile.ProjectHandle;
import org.openl.studio.projects.service.tables.StaleTableIds;
import org.openl.studio.projects.service.tables.TableInputService;
import org.openl.studio.projects.service.tables.TableModules;
import org.openl.studio.projects.service.tables.graph.ProjectTablesGraphService;
import org.openl.studio.projects.service.tests.ExecutionTestsResultRegistry;
import org.openl.studio.projects.service.tests.ProjectTestsExecutionProgressListener;
import org.openl.studio.projects.service.tests.RetainedTestUnit;
import org.openl.studio.projects.service.tests.TestRun;
import org.openl.studio.projects.service.tests.TestsExecutorService;
import org.openl.studio.projects.service.tests.TestsRerun;
import org.openl.studio.repositories.service.ProjectRevisionService;
import org.openl.studio.repositories.service.RepositoryConfigService;
import org.openl.types.IMemberMetaInfo;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;
import org.openl.types.java.JavaOpenClass;

/**
 * Reading the outcome of a test run: every test table as it is announced, the summary once the run has ended, and
 * an accepted request while it goes on.
 */
class ProjectsControllerTestsSummaryTest {

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;
    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final ResultFormat FORMAT = new ResultFormat(new ObjectMapper(), null);
    private static final String TABLE_URI = "file://test.xlsx#Sheet1!A1";
    private static final String TABLE_ID = "k3q7v2m5xahd4r2b";

    private final RulesProject project = mock(RulesProject.class);
    private final ProjectId projectId = ProjectIds.of("design", "Test");
    private final ExecutionTestsResultRegistry registry = new ExecutionTestsResultRegistry();
    private final WorkspaceProjectService projectService = mock(WorkspaceProjectService.class);
    private final SocketProjectAllTestsExecutionProgressListenerFactory listeners =
            mock(SocketProjectAllTestsExecutionProgressListenerFactory.class);
    private final ProjectObjectMapperService objectMapperService = mock(ProjectObjectMapperService.class);
    private ProjectsController controller;

    @BeforeEach
    void init() {
        when(project.getProjectId()).thenReturn(projectId);
        when(objectMapperService.currentFormat()).thenReturn(FORMAT);
        controller = new ProjectsController(projectService,
                mock(OpenedProjectService.class),
                mock(TestsExecutorService.class),
                registry,
                listeners,
                objectMapperService,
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
                return mock(WebStudio.class);
            }

            @Override
            protected SchemaGenerator getSchemaGenerator(ObjectMapper objectMapper) {
                return new ObjectSchemaGeneratorConfiguration().schemaGenerator(objectMapper);
            }
        };
    }

    private ResponseEntity<?> summary(String acceptMediaType) throws Exception {
        return summary(acceptMediaType, null);
    }

    private ResponseEntity<?> summary(String acceptMediaType, @Nullable String tableId) throws Exception {
        return summary(acceptMediaType, tableId, Pageable.unpaged());
    }

    private ResponseEntity<?> summary(String acceptMediaType, @Nullable String tableId, Pageable page)
            throws Exception {
        return controller.getTestsSummary(project, false, 5, false, false, false, tableId, page, acceptMediaType);
    }

    /** Runs no case again: the project was compiled again since the run. */
    private static final TestsRerun COMPILED_AGAIN = (method, test) -> null;

    /** A test run that has ended with the given tables. */
    private void ended(List<TestUnitsResults> tables) {
        ended(tables, TableModules.none());
    }

    /** A test run that has ended with the given tables, written in the given modules. */
    private void ended(List<TestUnitsResults> tables, TableModules modules) {
        registry.setTask(projectId, CompletableFuture.completedFuture(new TestRun(tables, modules)), FORMAT);
    }

    private static void assertNotReady(ResponseEntity<?> answer) {
        assertEquals(HttpStatus.ACCEPTED, answer.getStatusCode());
        assertEquals(ResultNotReadyView.ResultState.NOT_READY, ((ResultNotReadyView) answer.getBody()).status());
    }

    /**
     * The summary says where each test table is written as the run found it: a table of a project the tested one
     * depends on is named with that project.
     */
    @Test
    void getTestsSummary_namesTheProjectOfATestTableOfADependency() throws Exception {
        var modules = mock(TableModules.class);
        when(modules.locationOf(TABLE_URI))
                .thenReturn(new TableModules.TableLocation("example2", "dependency", "NotClickable"));
        ended(List.of(runTableOf(testSuiteNamed("DriverRun"), retained(returning("1", 100)))), modules);

        var table = ((TestsExecutionSummary) summary(JSON).getBody()).getContent().iterator().next();

        assertEquals("example2", table.module());
        assertEquals("dependency", table.projectId());
    }

    @Test
    void getTestsSummary_onceTheTestsHaveEnded() throws Exception {
        ended(List.of());

        var answer = summary(JSON);

        assertEquals(HttpStatus.OK, answer.getStatusCode());
        assertEquals(0, ((TestsExecutionSummary) answer.getBody()).getNumberOfTests());
    }

    /**
     * A summary asked for one test table reports, counts and pages that table alone. An id no test table of the run
     * has reports nothing, and a blank one is no filter.
     */
    @Test
    void getTestsSummary_ofOneTestTable() throws Exception {
        var driver = runTableOf(testSuiteNamed("DriverRun"), retained(returning("1", 100)));
        var vehicleSuite = testSuiteNamed("VehicleRun");
        var vehicleId = "vehiclerunqtvzmx";
        when(vehicleSuite.getTableId()).thenReturn(vehicleId);
        var vehicle = runTableOf(vehicleSuite, retained(returning("1", 200)), retained(returning("2", 300)));
        when(driver.getName()).thenReturn("DriverRun");
        when(vehicle.getName()).thenReturn("VehicleRun");
        when(driver.getNumberOfTests()).thenReturn(1);
        when(vehicle.getNumberOfTests()).thenReturn(2);
        ended(List.of(driver, vehicle));

        var one = (TestsExecutionSummary) summary(JSON, TABLE_ID).getBody();
        var none = (TestsExecutionSummary) summary(JSON, "unknown").getBody();
        var all = (TestsExecutionSummary) summary(JSON, " ").getBody();
        // Pages are cut from the results of the table alone: the second table of the run is the first page of its own.
        var vehiclePage = (TestsExecutionSummary) summary(JSON, vehicleId, Page.of(0, 1)).getBody();
        var pastTheTable = (TestsExecutionSummary) summary(JSON, TABLE_ID, Page.of(1, 1)).getBody();

        assertEquals(1L, one.getTotal());
        assertEquals(1, one.getNumberOfTests());
        assertEquals(TABLE_ID, one.getContent().iterator().next().tableId());
        assertEquals(0L, none.getTotal());
        assertEquals(0, none.getNumberOfTests());
        assertEquals(2L, all.getTotal());
        assertEquals(3, all.getNumberOfTests());
        assertEquals(1L, vehiclePage.getTotal());
        assertEquals(List.of(vehicleId),
                vehiclePage.getContent().stream().map(TestCaseExecutionResult::tableId).toList());
        assertEquals(1L, pastTheTable.getTotal());
        assertEquals(List.of(), List.copyOf(pastTheTable.getContent()));
    }

    /**
     * Tests still running have nothing to report: the request is accepted rather than refused, so the screen
     * asking after the summary raises no error while it waits.
     */
    @Test
    void getTestsSummary_whileTheTestsAreStillRunning() throws Exception {
        registry.setTask(projectId, new CompletableFuture<>(), FORMAT);

        assertNotReady(summary(JSON));
    }

    @Test
    void getTestsSummary_workbookWhileTheTestsAreStillRunning() throws Exception {
        registry.setTask(projectId, new CompletableFuture<>(), FORMAT);

        var answer = summary(XLSX);

        assertEquals(HttpStatus.ACCEPTED, answer.getStatusCode());
        assertNull(answer.getBody(), "a client that asked for a workbook is told by the status alone");
    }

    /**
     * The workbook holds what every case of a Run table returned. A case that gave its value back to free memory
     * runs again while its row is written; a case that holds its value is written as it is.
     */
    @Test
    void getTestsSummary_workbookOfARunTableWhoseValueWasReleased() throws Exception {
        var suite = testSuiteNamed("DriverRun");
        var premium = Map.of("premium", 100);
        var kept = retained(returning("1", premium));
        var ranAgain = new ArrayList<TestDescription>();
        var released = released(suite, returning("2", Map.of("premium", 150)), (method, test) -> {
            ranAgain.add(test);
            return returning("2", Map.of("premium", 150));
        });
        ended(List.of(runTableOf(suite, kept, released)));

        var answer = summary(XLSX);

        var written = writtenResults(answer);
        assertTrue(written.stream().anyMatch(cell -> cell.contains("100")), written::toString);
        assertTrue(written.stream().anyMatch(cell -> cell.contains("150")), written::toString);
        assertEquals(List.of(released.getTest()), ranAgain);
        assertTrue(RetainedTestUnit.isReleased(released.getActualResult()), "the run keeps what it kept");
        Reference.reachabilityFence(premium);
    }

    /** A workbook asked for one test table writes the results of that table alone. */
    @Test
    void getTestsSummary_workbookOfOneTestTable() throws Exception {
        var driverPremium = Map.of("premium", 4242);
        var vehiclePremium = Map.of("premium", 9797);
        var driver = runTableOf(testSuiteNamed("DriverRun"), retained(returning("1", driverPremium)));
        var vehicleSuite = testSuiteNamed("VehicleRun");
        when(vehicleSuite.getTableId()).thenReturn("vehiclerunqtvzmx");
        var vehicle = runTableOf(vehicleSuite, retained(returning("1", vehiclePremium)));
        ended(List.of(driver, vehicle));

        var written = writtenResults(summary(XLSX, TABLE_ID));

        assertTrue(written.stream().anyMatch(cell -> cell.contains("4242")), written::toString);
        assertTrue(written.stream().noneMatch(cell -> cell.contains("9797")), written::toString);
        Reference.reachabilityFence(driverPremium);
        Reference.reachabilityFence(vehiclePremium);
    }

    /** The cells of the first results sheet of the workbook answered, as they read. */
    private static List<String> writtenResults(ResponseEntity<?> answer) throws IOException {
        try (var content = ((Resource) answer.getBody()).getInputStream(); var workbook = new XSSFWorkbook(content)) {
            var formatter = new DataFormatter();
            return StreamSupport.stream(workbook.getSheet("Result 1").spliterator(), false)
                    .flatMap(row -> StreamSupport.stream(row.spliterator(), false))
                    .map(formatter::formatCellValue)
                    .toList();
        }
    }

    /**
     * A value that was given back to free memory cannot be had once the project was compiled again, and the
     * workbook is not written without it.
     */
    @Test
    void getTestsSummary_workbookOfATableWhoseValueWasReleasedOnceTheProjectWasCompiledAgain() {
        var suite = testSuiteNamed("DriverRun");
        ended(List.of(runTableOf(suite, released(suite, returning(Map.of("premium", 150)), COMPILED_AGAIN))));

        var refusal = assertThrows(NotFoundException.class, () -> summary(XLSX));
        assertEquals("openl.error.404.tests.execution.values.released.message", refusal.getErrorCode());
    }

    @Test
    void getTestsSummary_withoutATestRun() {
        assertThrows(NotFoundException.class, () -> summary(JSON));
    }

    @Test
    void getTestCaseResult_whileTheTestsAreStillRunning() {
        registry.setTask(projectId, new CompletableFuture<>(), FORMAT);

        assertNotReady(controller.getTestCaseResult(project, "table", "case", false));
    }

    @Test
    void getTestCaseResult_theRunHoldsNoSuchTable() {
        ended(List.of());

        assertThrows(NotFoundException.class, () -> controller.getTestCaseResult(project, "table", "case", false));
    }

    /** An id the test table had before a rename names it under the id it has now. */
    @Test
    void getTestCaseResult_byAnIdTheTableHadBeforeARename(@TempDir Path folder) {
        var premium = Map.of("premium", 150);
        ended(List.of(runTableOf(testSuiteNamed("DriverRun"), retained(returning(premium)))));
        openedIn(folder);
        StaleTableIds.renamed(folder, "renamedtableidxx", TABLE_ID);

        var answer = (TestUnitExecutionResult) controller.getTestCaseResult(project, "renamedtableidxx", "1", false)
                .getBody();

        assertEquals(150, answer.result().value().get("premium").asInt());
        Reference.reachabilityFence(premium);
    }

    @Test
    void getTestCaseResult_ofADeletedTable(@TempDir Path folder) {
        ended(List.of());
        openedIn(folder);
        StaleTableIds.deleted(folder, "deletedtableidxx");

        assertThrows(GoneException.class,
                () -> controller.getTestCaseResult(project, "deletedtableidxx", "case", false));
    }

    /** A case that still holds its values is read as it is kept, and nothing is run again. */
    @Test
    void getTestCaseResult_ofACaseThatHoldsItsValues() {
        var premium = Map.of("premium", 150);
        ended(List.of(runTableOf(testSuiteNamed("DriverRun"), retained(returning(premium)))));

        var answer = (TestUnitExecutionResult) controller.getTestCaseResult(project, TABLE_ID, "1", false).getBody();

        assertEquals(150, answer.result().value().get("premium").asInt());
        assertNull(answer.result().schema(), "a schema is written when it is asked for");
        Reference.reachabilityFence(premium);
    }

    /**
     * A case whose value was given back to free memory is run again, and what that returns is read. The run keeps
     * what it kept.
     */
    @Test
    void getTestCaseResult_ofACaseWhoseValueWasReleased() {
        var suite = testSuiteNamed("DriverRun");
        var ranAgain = returning(Map.of("premium", 150));
        var unit = returning(Map.of("premium", 150));
        var kept = released(suite, unit,
                (method, test) -> method == suite.getTestSuiteMethod() && test == unit.getTest() ? ranAgain : null);
        ended(List.of(runTableOf(suite, kept)));

        var answer = (TestUnitExecutionResult) controller.getTestCaseResult(project, TABLE_ID, "1", false).getBody();

        assertEquals(150, answer.result().value().get("premium").asInt());
        assertTrue(RetainedTestUnit.isReleased(kept.getActualResult()));
    }

    /** A value given back to free memory cannot be had once the project was compiled again. */
    @Test
    void getTestCaseResult_ofACaseWhoseValueWasReleasedOnceTheProjectWasCompiledAgain() {
        var suite = testSuiteNamed("DriverRun");
        ended(List.of(runTableOf(suite, released(suite, returning(Map.of("premium", 150)), COMPILED_AGAIN))));

        var refusal = assertThrows(NotFoundException.class,
                () -> controller.getTestCaseResult(project, TABLE_ID, "1", false));
        assertEquals("openl.error.404.tests.execution.values.released.message", refusal.getErrorCode());
    }

    /** A value a case holds is read a level at a time, and nothing is run again. */
    @Test
    void getTestCaseLines_ofAValueTheCaseHolds() {
        var premium = Map.of("premium", 150, "drivers", List.of("Sara", "John"));
        ended(List.of(runTableOf(testSuiteNamed("DriverRun"), retained(returning(premium)))));

        var level = linesOf(TestCaseValue.RESULT, 0, List.of());
        var byName = level.lines().stream().collect(Collectors.toMap(ValueLine::name, line -> line));
        // The path goes on with the segment of the line to open.
        var drivers = linesOf(TestCaseValue.RESULT, 0, List.of(byName.get("drivers").segment()));

        assertEquals(2, level.total());
        assertEquals(150, byName.get("premium").value().asInt());
        assertEquals(2, byName.get("drivers").size());
        assertEquals(List.of("[0]", "[1]"), drivers.lines().stream().map(ValueLine::name).toList());
        Reference.reachabilityFence(premium);
    }

    /**
     * A value the case gave back to free memory is had by running the case again. The case holds it again, so the
     * next level of it runs nothing.
     */
    @Test
    void getTestCaseLines_ofAValueTheCaseGaveBack() {
        var suite = testSuiteNamed("DriverRun");
        var ranAgain = returning(Map.of("premium", 150));
        var runs = new ArrayList<TestDescription>();
        var kept = released(suite, returning(Map.of("premium", 150)), (method, test) -> {
            runs.add(test);
            return ranAgain;
        });
        ended(List.of(runTableOf(suite, kept)));

        var level = linesOf(TestCaseValue.RESULT, 0, List.of());
        linesOf(TestCaseValue.RESULT, 0, List.of());

        assertEquals(150, level.lines().getFirst().value().asInt());
        assertEquals(List.of(kept.getTest()), runs);
        assertFalse(RetainedTestUnit.isReleased(kept.getActualResult()), "the case holds the value again");
    }

    /**
     * The values of a run are read with the object mapper the run started with. Another project may be open by now, and
     * its settings are not the ones of the run.
     */
    @Test
    void getTestCaseLines_readsWithTheObjectMapperOfTheRun() {
        var premium = Map.of("premium", 150, "drivers", List.of("Sara"));
        var numbersAsText = new ObjectMapper()
                .registerModule(new SimpleModule().addSerializer(Integer.class, ToStringSerializer.instance));
        var tables = List.of(runTableOf(testSuiteNamed("DriverRun"), retained(returning(premium))));
        registry.setTask(projectId,
                CompletableFuture.completedFuture(new TestRun(tables, TableModules.none())),
                new ResultFormat(numbersAsText, null));

        var level = linesOf(TestCaseValue.RESULT, 0, List.of());
        linesOf(TestCaseValue.RESULT, 0, List.of("0"));

        assertTrue(level.lines().stream().anyMatch(line -> line.value() != null && line.value().isTextual()),
                level::toString);
        verifyNoInteractions(objectMapperService);
        Reference.reachabilityFence(premium);
    }

    @Test
    void getTestCaseLines_ofAValueTheCaseDoesNotHave() {
        ended(List.of(runTableOf(testSuiteNamed("DriverRun"), retained(returning(Map.of("premium", 150))))));

        for (var missing : List.<Runnable>of(
                () -> linesOf(TestCaseValue.RESULT, 0, List.of("discount")),
                () -> linesOf(TestCaseValue.PARAMETER, 0, List.of()),
                () -> linesOf(TestCaseValue.ASSERTION, 0, List.of()))) {
            var refusal = assertThrows(NotFoundException.class, missing::run);
            assertEquals("openl.error.404.tests.execution.value.message", refusal.getErrorCode());
        }
    }

    /** A segment of a path is kept whole, commas and all, and a path of several segments keeps each of them. */
    @Test
    void getTestCaseLines_keepsTheSegmentsOfAPathWhole() {
        var binder = new WebDataBinder(null, "path");
        controller.keepPathSegmentsWhole(binder);

        assertEquals(List.of("Total, EUR"), binder.convertIfNecessary("Total, EUR", List.class));
        assertEquals(List.of("a,b", "c"), binder.convertIfNecessary(new String[]{"a,b", "c"}, List.class));
    }

    /** A comparison is read by what came out for it and by what it expected alike. */
    @Test
    void getTestCaseLines_ofWhatAComparisonExpected() {
        var premium = Map.of("premium", 150);
        var unit = returning(premium);
        when(unit.getComparisonResults()).thenReturn(
                List.of(new ComparedResult("_res_", Map.of("total", 140), premium, TestStatus.TR_NEQ)));
        ended(List.of(runTableOf(testSuiteNamed("DriverRun"), retained(unit))));

        var actual = linesOf(TestCaseValue.ASSERTION, 0, List.of());
        var expected = linesOf(TestCaseValue.EXPECTED, 0, List.of());

        assertEquals(List.of("premium"), actual.lines().stream().map(ValueLine::name).toList());
        assertEquals(List.of("total"), expected.lines().stream().map(ValueLine::name).toList());
        assertEquals(140, expected.lines().getFirst().value().asInt());
        Reference.reachabilityFence(premium);
    }

    /** A level of a value of case 1 of the test table, the first page of it. */
    private ValueLevel linesOf(TestCaseValue of, int index, List<String> path) {
        return (ValueLevel) controller.getTestCaseLines(project, TABLE_ID, "1", of, index, path, 0, 100).getBody();
    }

    /**
     * A test table that has run is announced the way the screen reads the results: an input with inner structure
     * is referred to instead of written, and no schema is written.
     */
    @Test
    void runAllTests_announcesATestTableWithItsValuesReferredTo() {
        var handle = mock(ProjectHandle.class);
        var model = mock(ProjectModel.class);
        var workspace = mock(UserWorkspace.class);
        var listener = mock(ProjectTestsExecutionProgressListener.class);
        when(projectService.openProject(project, null)).thenReturn(handle);
        when(handle.awaitCompiled()).thenReturn(model);
        when(projectService.getUserWorkspace()).thenReturn(workspace);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Function<TestUnitsResults, TestCaseExecutionResult>> announcement =
                ArgumentCaptor.forClass(Function.class);
        when(listeners.create(any(), any(), announcement.capture())).thenReturn(listener);

        controller.runAllTests(project, null, null, null);

        var input = announcement.getValue().apply(testTableGiven(Map.of("name", "Sara")))
                .testUnits().getFirst().parameters().getFirst();
        assertEquals(Boolean.TRUE, input.lazy());
        assertNull(input.value(), "the value is read when the screen asks for it");
        assertNull(input.schema(), "the screen reads no schema");
    }

    /** The results of a test table of one case that passed with the given input. */
    private static TestUnitsResults testTableGiven(Object input) {
        var results = mock(TestUnitsResults.class);
        var testSuite = testSuiteNamed("DriverTest");
        var testUnit = mock(ITestUnit.class);
        var test = mock(TestDescription.class);
        when(results.getTestSuite()).thenReturn(testSuite);
        when(results.getFilteredTestUnits(false, 5)).thenReturn(List.of(testUnit));
        when(results.getTestDataColumnDisplayNames()).thenReturn(new String[]{"Driver"});
        when(results.getContextColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getTestResultColumnDisplayNames()).thenReturn(new String[0]);
        when(testUnit.getTest()).thenReturn(test);
        when(testUnit.getResultStatus()).thenReturn(TestStatus.TR_OK);
        when(testUnit.getContextParams(results)).thenReturn(ParameterWithValueDeclaration.EMPTY_ARRAY);
        when(test.getExecutionParams()).thenReturn(new ParameterWithValueDeclaration[]{
                new ParameterWithValueDeclaration("driver", input, mock(IOpenClass.class))});
        return results;
    }

    /** Opens the project in a workspace folder. */
    private void openedIn(Path folder) {
        var descriptor = new ProjectDescriptor();
        descriptor.setProjectFolder(folder);
        when(project.isOpened()).thenReturn(true);
        when(projectService.getProjectDescriptor(project)).thenReturn(descriptor);
    }

    /** A test table of the given name, known by {@link #TABLE_ID}. */
    private static TestSuite testSuiteNamed(String name) {
        var testSuite = mock(TestSuite.class);
        var testMethod = mock(TestSuiteMethod.class);
        var testedMethod = mock(IOpenMethod.class);
        var signature = mock(IMethodSignature.class);
        var methodInfo = mock(IMemberMetaInfo.class);
        var syntaxNode = mock(TableSyntaxNode.class);
        var properties = mock(ITableProperties.class);
        when(testSuite.getTestSuiteMethod()).thenReturn(testMethod);
        when(testSuite.getUri()).thenReturn(TABLE_URI);
        when(testSuite.getTableId()).thenReturn(TABLE_ID);
        when(testSuite.getTestedMethod()).thenReturn(testedMethod);
        when(testedMethod.getSignature()).thenReturn(signature);
        when(signature.getParameterTypes()).thenReturn(new IOpenClass[0]);
        when(testMethod.getInfo()).thenReturn(methodInfo);
        when(testMethod.getSyntaxNode()).thenReturn(syntaxNode);
        when(methodInfo.getSyntaxNode()).thenReturn(syntaxNode);
        when(syntaxNode.getTableProperties()).thenReturn(properties);
        when(properties.getName()).thenReturn(name);
        return testSuite;
    }

    /** The results of a Run table of the given suite, with the given cases. */
    private static TestUnitsResults runTableOf(TestSuite suite, ITestUnit... units) {
        var results = mock(TestUnitsResults.class);
        var tests = Stream.of(units).map(ITestUnit::getTest).toArray(TestDescription[]::new);
        when(suite.getTestSuiteMethod().getTests()).thenReturn(tests);
        when(suite.getTestSuiteMethod().isRunMethod()).thenReturn(true);
        when(results.getTestSuite()).thenReturn(suite);
        when(results.isRunmethod()).thenReturn(true);
        when(results.getTestUnits()).thenReturn(List.of(units));
        when(results.getTestDataColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getContextColumnDisplayNames()).thenReturn(new String[0]);
        when(results.getTestResultColumnDisplayNames()).thenReturn(new String[0]);
        return results;
    }

    /** A case of a Run table, the first one, that returned the given value. */
    private static ITestUnit returning(Object value) {
        return returning("1", value);
    }

    /** A case of a Run table that returned the given value. */
    private static ITestUnit returning(String id, Object value) {
        var unit = mock(ITestUnit.class);
        var test = mock(TestDescription.class);
        when(unit.getTest()).thenReturn(test);
        when(unit.getResultStatus()).thenReturn(TestStatus.TR_OK);
        when(unit.getActualResult()).thenReturn(value);
        when(unit.getActualParam()).thenReturn(new ParameterWithValueDeclaration("actual", value));
        when(unit.getComparisonResults()).thenReturn(List.of());
        when(unit.getContextParams(any())).thenReturn(ParameterWithValueDeclaration.EMPTY_ARRAY);
        var testedMethod = mock(IOpenMethod.class);
        when(testedMethod.getType()).thenReturn(JavaOpenClass.OBJECT);
        when(test.getId()).thenReturn(id);
        when(test.getTestedMethod()).thenReturn(testedMethod);
        when(test.getExecutionParams()).thenReturn(ParameterWithValueDeclaration.EMPTY_ARRAY);
        return unit;
    }

    /** The case as a run keeps it, its value still held: it runs nothing again. */
    private static RetainedTestUnit retained(ITestUnit unit) {
        return new RetainedTestUnit(unit, mock(TestSuiteMethod.class), (method, test) -> {
            throw new AssertionError("nothing is run again");
        }, SoftReference::new);
    }

    /**
     * A case of the test table as a run keeps it, once its values were given back: it runs again the given way, and
     * holds again what running again returns.
     */
    private static RetainedTestUnit released(TestSuite suite, ITestUnit unit, TestsRerun rerun) {
        var held = new ArrayList<Reference<Object>>();
        var released = new RetainedTestUnit(unit, suite.getTestSuiteMethod(), rerun, value -> {
            var reference = new SoftReference<>(value);
            held.add(reference);
            return reference;
        });
        held.forEach(Reference::clear);
        return released;
    }
}
