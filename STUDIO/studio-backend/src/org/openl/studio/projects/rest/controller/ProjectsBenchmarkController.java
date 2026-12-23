package org.openl.studio.projects.rest.controller;

import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.victools.jsonschema.generator.SchemaGenerator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Lookup;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.testmethod.TestSuiteMethod;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.common.model.ResultNotReadyView;
import org.openl.studio.projects.messaging.SocketBenchmarkExecutionProgressListenerFactory;
import org.openl.studio.projects.model.benchmark.BenchmarkResult;
import org.openl.studio.projects.model.benchmark.BenchmarkResultMapper;
import org.openl.studio.projects.rest.annotations.ChangesNothing;
import org.openl.studio.projects.rest.annotations.ProjectId;
import org.openl.studio.projects.service.DispatchedVersionCheck;
import org.openl.studio.projects.service.ExecutionStatus;
import org.openl.studio.projects.service.ProjectObjectMapperService;
import org.openl.studio.projects.service.WorkspaceProjectService;
import org.openl.studio.projects.service.benchmark.BenchmarkExecutorService;
import org.openl.studio.projects.service.benchmark.ExecutionBenchmarkResultRegistry;
import org.openl.studio.projects.service.trace.TableInputParserService;
import org.openl.util.StringUtils;

/**
 * REST controller for measuring how fast a table runs.
 * <p>
 * A benchmark runs the table over and over until the measurement lasts long enough to be meaningful, and
 * reports how long a single run took. The measurements of a session are kept, so that several of them can be
 * compared with each other.
 * </p>
 */
@RequiredArgsConstructor
@RestController
@RequestMapping(value = "/projects/{projectId}/benchmarks", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Projects: Benchmark (BETA)", description = "Experimental benchmark API")
@Validated
public class ProjectsBenchmarkController {

    private final WorkspaceProjectService projectService;
    private final BenchmarkExecutorService benchmarkExecutorService;
    private final ExecutionBenchmarkResultRegistry benchmarkResultRegistry;
    private final SocketBenchmarkExecutionProgressListenerFactory listenerFactory;
    private final TableInputParserService inputParserService;
    private final ProjectObjectMapperService objectMapperService;

    @Lookup
    protected SchemaGenerator getSchemaGenerator(ObjectMapper objectMapper) {
        // Spring overrides this method with a lookup of the bean; the stub itself never runs.
        throw new UnsupportedOperationException("Overridden by the Spring @Lookup container");
    }

    @Operation(summary = "benchmark.start.summary", description = "benchmark.start.desc",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = Object.class))))
    @ApiResponse(responseCode = "202", description = "benchmark.start.202.desc")
    @ApiResponse(responseCode = "404", description = "benchmark.start.404.desc")
    @ChangesNothing
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void startBenchmark(
            @ProjectId @PathVariable("projectId") RulesProject project,
            @RequestParam("tableId") @Parameter(description = "benchmark.param.table-id.desc") String tableId,
            @RequestParam(value = "testRanges", required = false) @Parameter(description = "benchmark.param.test-ranges.desc") String testRanges,
            @RequestParam(value = "fromModule", required = false) @Parameter(description = "benchmark.param.from-module.desc") String fromModule,
            @Parameter(description = "benchmark.param.input-json.desc") @RequestBody(required = false) String inputJson) {

        var projectId = project.getProjectId();
        var user = projectService.getUserWorkspace().getUser();
        // a blank `?fromModule=` means the whole project, not a module named "" (which would fail to resolve)
        var moduleName = StringUtils.trimToNull(fromModule);
        var projectModel = projectService.openProject(project, moduleName).awaitCompiled();
        var currentOpenedModule = moduleName != null;

        var table = RunnableTables.require(projectModel, tableId);

        var uri = table.getUri();
        var method = currentOpenedModule
                ? projectModel.getOpenedModuleMethod(uri)
                : projectModel.getMethod(uri);

        if (method == null) {
            throw new NotFoundException("table.message");
        }

        // A test table states its own input, in the test cases the benchmark is taken over. Any other table is
        // measured over the input the caller gives it, the way the Run API runs it.
        Object[] params = null;
        IRulesRuntimeContext runtimeContext = null;
        if (method instanceof TestSuiteMethod testSuiteMethod && StringUtils.isNotBlank(testRanges)) {
            TestCaseRanges.requireKnownCases(testSuiteMethod, testRanges);
        }
        if (!(method instanceof TestSuiteMethod)) {
            var parseResult = inputParserService.parseInput(inputJson, method,
                    objectMapperService.createObjectMapper());
            inputParserService.validateInput(parseResult, DispatchedVersionCheck.select(projectModel, method, uri,
                    parseResult.runtimeContext(), parseResult.params(), currentOpenedModule));
            params = parseResult.params();
            runtimeContext = parseResult.runtimeContext();
        }

        benchmarkResultRegistry.cancelIfAny();

        var listener = listenerFactory.create(user, projectId, tableId);
        listener.onStatusChanged(ExecutionStatus.PENDING);

        var benchmarkTask = benchmarkExecutorService.benchmark(listener, projectModel, table, testRanges, params,
                runtimeContext, currentOpenedModule);

        benchmarkResultRegistry.setTask(projectId, benchmarkTask);
        projectService.getWebStudio().keepTurnWhile(benchmarkTask, benchmarkResultRegistry.dropping(benchmarkTask));
    }

    @Operation(summary = "benchmark.list.summary", description = "benchmark.list.desc")
    @ApiResponse(responseCode = "200", description = "benchmark.list.200.desc",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    array = @ArraySchema(schema = @Schema(implementation = BenchmarkResult.class))))
    @ApiResponse(responseCode = "410", description = "execution.outdated.410.desc")
    @ApiResponse(responseCode = "202", description = "benchmark.list.202.desc",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ResultNotReadyView.class)))
    @GetMapping
    // The endpoint answers with another body while the result is not ready yet.
    @SuppressWarnings("java:S1452")
    public ResponseEntity<?> getBenchmarks(@ProjectId @PathVariable("projectId") RulesProject project) {
        var projectId = project.getProjectId();
        benchmarkResultRegistry.refuseIfOutdated(projectId);
        if (benchmarkResultRegistry.hasTask(projectId) && !benchmarkResultRegistry.isDone(projectId)) {
            // The measurement goes on: the request is accepted, and there is nothing to report until it has ended.
            return ResultNotReadyView.accepted();
        }
        var measurements = benchmarkResultRegistry.collect(projectId);
        if (measurements.isEmpty()) {
            return ResponseEntity.ok(List.of());
        }
        var objectMapper = objectMapperService.createObjectMapper();
        var mapper = new BenchmarkResultMapper(objectMapper, getSchemaGenerator(objectMapper),
                projectService.getSpreadsheetResultNamingStrategy());
        return ResponseEntity.ok(measurements.stream()
                .map(mapper::mapResult)
                .toList());
    }

    @Operation(summary = "benchmark.stop.summary", description = "benchmark.stop.desc")
    @ApiResponse(responseCode = "204", description = "benchmark.stop.204.desc")
    @ChangesNothing
    @DeleteMapping("/running")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void stopBenchmark(@ProjectId @PathVariable("projectId") RulesProject project) {
        benchmarkResultRegistry.cancel(project.getProjectId());
    }

    @Operation(summary = "benchmark.delete.summary", description = "benchmark.delete.desc")
    @ApiResponse(responseCode = "204", description = "benchmark.delete.204.desc")
    @ChangesNothing
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteBenchmarks(
            @ProjectId @PathVariable("projectId") RulesProject project,
            @RequestParam(value = "id", required = false) @Parameter(description = "benchmark.param.id.desc") List<String> ids) {
        benchmarkResultRegistry.forget(project.getProjectId(), ids == null ? List.of() : ids);
    }
}
