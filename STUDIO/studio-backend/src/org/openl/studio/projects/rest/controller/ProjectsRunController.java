package org.openl.studio.projects.rest.controller;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Objects;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.victools.jsonschema.generator.SchemaGenerator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Lookup;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import org.openl.message.Severity;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.testmethod.TestSuiteMethod;
import org.openl.rules.testmethod.export.RulesResultExport;
import org.openl.rules.ui.ProjectModel;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.common.model.ResultNotReadyView;
import org.openl.studio.common.utils.WebTool;
import org.openl.studio.projects.messaging.SocketRunExecutionProgressListenerFactory;
import org.openl.studio.projects.model.run.RunExecutionResult;
import org.openl.studio.projects.model.run.RunExecutionResultMapper;
import org.openl.studio.projects.rest.annotations.ChangesNothing;
import org.openl.studio.projects.rest.annotations.ProjectId;
import org.openl.studio.projects.service.DispatchedVersionCheck;
import org.openl.studio.projects.service.ExecutionStatus;
import org.openl.studio.projects.service.ProjectObjectMapperService;
import org.openl.studio.projects.service.WorkspaceProjectService;
import org.openl.studio.projects.service.run.ExecutionRunResultRegistry;
import org.openl.studio.projects.service.run.RunExecutorService;
import org.openl.studio.projects.service.trace.TableInputParserService;
import org.openl.util.StringUtils;

/**
 * REST controller for executing regular (non-test) methods.
 * <p>
 * For test table execution, use the Tests API ({@code ProjectsController}) instead.
 * </p>
 */
@RequiredArgsConstructor
@RestController
@RequestMapping(value = "/projects/{projectId}/run", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Projects: Run (BETA)", description = "Experimental run execution API")
@Validated
public class ProjectsRunController {

    private static final String APPLICATION_XLSX_MEDIATYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final WorkspaceProjectService projectService;
    private final RunExecutorService runExecutorService;
    private final ExecutionRunResultRegistry runResultRegistry;
    private final SocketRunExecutionProgressListenerFactory listenerFactory;
    private final TableInputParserService inputParserService;
    private final ProjectObjectMapperService objectMapperService;

    @Lookup
    protected SchemaGenerator getSchemaGenerator(ObjectMapper objectMapper) {
        // Spring overrides this method with a lookup of the bean; the stub itself never runs.
        throw new UnsupportedOperationException("Overridden by the Spring @Lookup container");
    }

    @Operation(summary = "run.start.summary", description = "run.start.desc",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = Object.class))))
    @ApiResponse(responseCode = "202", description = "run.start.202.desc")
    @ChangesNothing
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void startRun(
            @ProjectId @PathVariable("projectId") RulesProject project,
            @RequestParam("tableId") @Parameter(description = "run.param.table-id.desc") String tableId,
            @RequestParam(value = "fromModule", required = false) @Parameter(description = "run.param.from-module.desc") String fromModule,
            @Parameter(description = "run.param.input-json.desc") @RequestBody(required = false) String inputJson) {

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

        if (method instanceof TestSuiteMethod) {
            throw new BadRequestException("run.test-table.not.supported.message");
        }
        refuseIfNotCompiled(projectModel, uri, currentOpenedModule);
        if (method == null) {
            throw new NotFoundException("table.message");
        }

        var parseResult = inputParserService.parseInput(inputJson, method, objectMapperService.createObjectMapper());
        var selection = DispatchedVersionCheck.select(projectModel, method, uri, parseResult.runtimeContext(),
                parseResult.params(), currentOpenedModule);
        DispatchedVersionCheck.refuseIfBroken(projectModel, selection, currentOpenedModule);
        inputParserService.validateInput(parseResult, selection);

        runResultRegistry.cancelIfAny();

        var listener = listenerFactory.create(user, projectId, tableId);
        listener.onStatusChanged(ExecutionStatus.PENDING);

        var runTask = runExecutorService.runMethod(
                listener, projectModel, table, parseResult.params(), parseResult.runtimeContext(),
                currentOpenedModule);

        runResultRegistry.setTask(projectId, runTask);
        projectService.getWebStudio().keepTurnWhile(runTask, runResultRegistry.dropping(runTask));
    }

    private static void refuseIfNotCompiled(ProjectModel projectModel, String uri, boolean currentOpenedModule) {
        var errors = currentOpenedModule
                ? projectModel.getOpenedModuleMessagesByTsn(uri, Severity.ERROR)
                : projectModel.getMessagesByTsn(uri, Severity.ERROR);
        if (!errors.isEmpty()) {
            var summary = Objects.toString(errors.getFirst().getSummary(), "").lines().findFirst().orElse("");
            throw new ConflictException("run.table.compile.errors.message", summary);
        }
    }

    @Operation(summary = "run.get-result.summary", description = "run.get-result.desc")
    @ApiResponse(responseCode = "404", description = "run.execution.task.message")
    @ApiResponse(responseCode = "410", description = "execution.outdated.410.desc")
    @ApiResponse(responseCode = "202", description = "run.get-result.202.desc",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ResultNotReadyView.class)))
    @ApiResponse(responseCode = "406", description = "Requested media type is not acceptable")
    @ApiResponse(
            responseCode = "200",
            description = "run.get-result.200.desc",
            headers = {
                    @Header(name = HttpHeaders.CONTENT_DISPOSITION, description = "header.content-disposition.desc")
            },
            content = {
                    @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = RunExecutionResult.class)),
                    @Content(mediaType = APPLICATION_XLSX_MEDIATYPE, schema = @Schema(type = "string", format = "binary"))
            }
    )
    @GetMapping(value = "/result", produces = {MediaType.APPLICATION_JSON_VALUE, APPLICATION_XLSX_MEDIATYPE})
    // The endpoint answers with JSON, a workbook or a status, depending on the run state and the Accept header.
    @SuppressWarnings("java:S1452")
    public ResponseEntity<?> getResult(
            @ProjectId @PathVariable("projectId") RulesProject project,
            // Asked for neither, the workbook is the one the download this endpoint replaced produced:
            // the values ResultExport writes without being told otherwise.
            @RequestParam(value = "skipEmptyParameters", defaultValue = "true")
            @Parameter(description = "run.param.skip-empty-parameters.desc") boolean skipEmptyParameters,
            @RequestParam(value = "flattenParameters", defaultValue = "false")
            @Parameter(description = "run.param.flatten-parameters.desc") boolean flattenParameters,
            @RequestParam(value = "spreadsheet", defaultValue = "false")
            @Parameter(description = "run.param.spreadsheet.desc") boolean spreadsheet,
            @Parameter(required = true, schema = @Schema(allowableValues = {MediaType.APPLICATION_JSON_VALUE, APPLICATION_XLSX_MEDIATYPE}))
            @RequestHeader(name = HttpHeaders.ACCEPT)
            String acceptMediaType) throws IOException {

        var projectId = project.getProjectId();
        runResultRegistry.refuseIfOutdated(projectId);
        if (!runResultRegistry.hasTask(projectId)) {
            throw new NotFoundException("run.execution.task.message");
        }
        if (!runResultRegistry.isDone(projectId)) {
            // The run goes on: the request is accepted, and there is nothing to report until it has ended. A
            // client that asked for a workbook is told by the status alone: it did not ask for JSON.
            return MediaType.APPLICATION_JSON_VALUE.equalsIgnoreCase(acceptMediaType)
                    ? ResultNotReadyView.accepted()
                    : ResponseEntity.accepted().build();
        }
        var results = runResultRegistry.getResultIfDone(projectId);
        if (results == null) {
            throw new NotFoundException("run.execution.task.message");
        }

        if (MediaType.APPLICATION_JSON_VALUE.equalsIgnoreCase(acceptMediaType)) {
            var objectMapper = objectMapperService.createObjectMapper();
            var schemaGenerator = getSchemaGenerator(objectMapper);
            var mapper = new RunExecutionResultMapper(objectMapper, schemaGenerator,
                    projectService.getSpreadsheetResultNamingStrategy());
            return ResponseEntity.ok(mapper.mapResult(results, spreadsheet));
        } else if (APPLICATION_XLSX_MEDIATYPE.equalsIgnoreCase(acceptMediaType)) {
            var output = new ByteArrayOutputStream();
            new RulesResultExport().export(output, Integer.MAX_VALUE, skipEmptyParameters, flattenParameters, results);
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, WebTool.getContentDispositionValue("run-result.xlsx"))
                    .header(HttpHeaders.CONTENT_TYPE, APPLICATION_XLSX_MEDIATYPE)
                    .body(output.toByteArray());
        }
        return ResponseEntity.status(HttpStatus.NOT_ACCEPTABLE).build();
    }

    @Operation(summary = "run.cancel.summary", description = "run.cancel.desc")
    @ApiResponse(responseCode = "204", description = "run.cancel.204.desc")
    @ChangesNothing
    @DeleteMapping
    public void cancelRun(@ProjectId @PathVariable("projectId") RulesProject project) {
        runResultRegistry.clear(project.getProjectId());
    }

}
