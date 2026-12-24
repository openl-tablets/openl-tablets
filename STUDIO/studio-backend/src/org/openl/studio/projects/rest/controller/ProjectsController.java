package org.openl.studio.projects.rest.controller;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.ref.Reference;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import com.fasterxml.jackson.annotation.JsonView;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.victools.jsonschema.generator.SchemaGenerator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.Explode;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.enums.ParameterStyle;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Lookup;
import org.springframework.beans.propertyeditors.CustomCollectionEditor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import org.openl.rules.common.ProjectException;
import org.openl.rules.project.abstraction.ProjectStatus;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.repository.api.Pageable;
import org.openl.rules.rest.model.UserInfoModel;
import org.openl.rules.table.IOpenLTable;
import org.openl.rules.testmethod.ITestUnit;
import org.openl.rules.testmethod.TestSuiteMethod;
import org.openl.rules.testmethod.TestUnitsResults;
import org.openl.rules.testmethod.export.TestResultExport;
import org.openl.rules.ui.ProjectModel;
import org.openl.rules.ui.WebStudio;
import org.openl.rules.ui.WorkbookWrites;
import org.openl.rules.webstudio.web.repository.CommentValidator;
import org.openl.rules.workspace.ProjectIds;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.common.model.GenericView;
import org.openl.studio.common.model.PageResponse;
import org.openl.studio.common.model.ResultNotReadyView;
import org.openl.studio.common.projection.FieldProjectionSupport;
import org.openl.studio.common.utils.WebTool;
import org.openl.studio.common.web.EntityVersions;
import org.openl.studio.projects.messaging.SocketProjectAllTestsExecutionProgressListenerFactory;
import org.openl.studio.projects.model.BranchScope;
import org.openl.studio.projects.model.CreateBranchModel;
import org.openl.studio.projects.model.ExecutionValueLevels;
import org.openl.studio.projects.model.MigrationScope;
import org.openl.studio.projects.model.ModuleViewModel;
import org.openl.studio.projects.model.ProjectBranchInfo;
import org.openl.studio.projects.model.ProjectInclude;
import org.openl.studio.projects.model.ProjectMigrationView;
import org.openl.studio.projects.model.ProjectStatusUpdateModel;
import org.openl.studio.projects.model.ProjectTypeView;
import org.openl.studio.projects.model.ProjectViewModel;
import org.openl.studio.projects.model.ProjectsPageResponse;
import org.openl.studio.projects.model.PropertyDefinitionView;
import org.openl.studio.projects.model.ValueLevel;
import org.openl.studio.projects.model.modules.ModuleGraphView;
import org.openl.studio.projects.model.tables.AppendTableView;
import org.openl.studio.projects.model.tables.CopyTableRequest;
import org.openl.studio.projects.model.tables.CreateNewTableRequest;
import org.openl.studio.projects.model.tables.EditableTableView;
import org.openl.studio.projects.model.tables.RawTableSourceAction;
import org.openl.studio.projects.model.tables.RawTableSourceActions;
import org.openl.studio.projects.model.tables.SummaryTableView;
import org.openl.studio.projects.model.tables.TableDetailsView;
import org.openl.studio.projects.model.tables.TableEditorsView;
import org.openl.studio.projects.model.tables.TableFormatResultView;
import org.openl.studio.projects.model.tables.TableIdView;
import org.openl.studio.projects.model.tables.TableInputView;
import org.openl.studio.projects.model.tables.TableNodeView;
import org.openl.studio.projects.model.tables.TablePropertiesUpdate;
import org.openl.studio.projects.model.tables.TablePropertiesView;
import org.openl.studio.projects.model.tables.TableSearchScope;
import org.openl.studio.projects.model.tables.TableSort;
import org.openl.studio.projects.model.tables.TableTargetView;
import org.openl.studio.projects.model.tables.TableTestView;
import org.openl.studio.projects.model.tables.TableView;
import org.openl.studio.projects.model.tables.TestCaseView;
import org.openl.studio.projects.model.tests.TestCaseExecutionResult;
import org.openl.studio.projects.model.tests.TestCaseValue;
import org.openl.studio.projects.model.tests.TestExecutionSummaryQuery;
import org.openl.studio.projects.model.tests.TestUnitExecutionResult;
import org.openl.studio.projects.model.tests.TestsExecutionSummary;
import org.openl.studio.projects.model.tests.TestsExecutionSummaryResponseMapper;
import org.openl.studio.projects.rest.annotations.ChangesNothing;
import org.openl.studio.projects.rest.annotations.ProjectId;
import org.openl.studio.projects.service.AbstractExecutionResultRegistry.Completed;
import org.openl.studio.projects.service.OpenedProjectService;
import org.openl.studio.projects.service.ProjectCriteriaQuery;
import org.openl.studio.projects.service.ProjectMigrationService;
import org.openl.studio.projects.service.ProjectObjectMapperService;
import org.openl.studio.projects.service.ProjectTableCriteriaQuery;
import org.openl.studio.projects.service.ResultFormat;
import org.openl.studio.projects.service.WorkspaceProjectService;
import org.openl.studio.projects.service.WorkspaceProjectService.WrittenTable;
import org.openl.studio.projects.service.graph.GraphDirection;
import org.openl.studio.projects.service.merge.ProjectsMergeConflictsSessionHolder;
import org.openl.studio.projects.service.modules.ModuleGraphService;
import org.openl.studio.projects.service.project.compile.ProjectHandle;
import org.openl.studio.projects.service.tables.StaleTableIds;
import org.openl.studio.projects.service.tables.TableInputService;
import org.openl.studio.projects.service.tables.TableModules;
import org.openl.studio.projects.service.tables.graph.GraphLayer;
import org.openl.studio.projects.service.tables.graph.ProjectTablesGraphService;
import org.openl.studio.projects.service.tables.read.RawTableRead;
import org.openl.studio.projects.service.tests.ExecutionTestsResultRegistry;
import org.openl.studio.projects.service.tests.RetainedTestUnit;
import org.openl.studio.projects.service.tests.TestExecutionStatus;
import org.openl.studio.projects.service.tests.TestRun;
import org.openl.studio.projects.service.tests.TestsExecutorService;
import org.openl.studio.repositories.model.ProjectRevision;
import org.openl.studio.repositories.model.RepositoryConfigModel;
import org.openl.studio.repositories.service.ProjectRevisionService;
import org.openl.studio.repositories.service.RepositoryConfigService;
import org.openl.studio.rest.resolver.PaginationDefault;
import org.openl.util.StringUtils;

/**
 * Projects REST controller
 *
 * @author Vladyslav Pikus
 */
@RestController
@RequestMapping(value = "/projects", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Projects (BETA)", description = "Experimental projects API")
@Validated
@RequiredArgsConstructor
@Slf4j
public class ProjectsController {

    /** How many cases of a test table a page carries unless the client asks for another size. */
    private static final int TEST_CASE_PAGE_SIZE = 25;

    private static final String TAGS_PREFIX = "tags.";
    private static final String PROPERTIES_PREFIX = "properties.";
    private static final String APPLICATION_XLSX_MEDIATYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final WorkspaceProjectService projectService;
    private final OpenedProjectService openedProjectService;
    private final TestsExecutorService testsExecutorService;
    private final ExecutionTestsResultRegistry executionTestsResultRegistry;
    private final SocketProjectAllTestsExecutionProgressListenerFactory socketProjectAllTestsExecutionProgressListenerFactory;
    private final ProjectObjectMapperService objectMapperService;
    private final ProjectsMergeConflictsSessionHolder conflictsSessionHolder;
    private final ProjectTablesGraphService graphService;
    private final ModuleGraphService moduleGraphService;
    private final RepositoryConfigService repositoryConfigService;
    private final ProjectMigrationService migrationService;
    private final ProjectRevisionService projectRevisionService;
    private final TableInputService tableInputService;
    private final FieldProjectionSupport fieldProjection;

    @Lookup
    public WebStudio getWebStudio() {
        // Spring overrides this method with a lookup of the bean; the stub itself never runs.
        throw new UnsupportedOperationException("Overridden by the Spring @Lookup container");
    }

    /**
     * Marks the module a write changed to be compiled again, and nothing besides it, or the whole project for a
     * write that may have added a module to the project rather than written into one.
     *
     * <p>Called where a write returned, never where it was refused: a write that did not happen changed no
     * workbook, and asking for the module to be built again on account of it throws away what the session has
     * compiled for nothing.
     *
     * @param intoAModuleOfItsOwn whether the write landed in a module the project already had
     */
    private void recompileWrittenModule(RulesProject project, boolean intoAModuleOfItsOwn) {
        if (intoAModuleOfItsOwn) {
            getWebStudio().recompileCurrentModule();
        } else {
            getWebStudio().reset(project.getProjectId());
        }
    }

    @Lookup
    protected SchemaGenerator getSchemaGenerator(ObjectMapper objectMapper) {
        // Spring overrides this method with a lookup of the bean; the stub itself never runs.
        throw new UnsupportedOperationException("Overridden by the Spring @Lookup container");
    }

    /** The generator for the input a table takes. It also records the defaults a datatype declares. */
    @Lookup("inputSchemaGenerator")
    protected SchemaGenerator getInputSchemaGenerator(ObjectMapper objectMapper) {
        // Spring overrides this method with a lookup of the bean; the stub itself never runs.
        throw new UnsupportedOperationException("Overridden by the Spring @Lookup container");
    }

    @GetMapping
    @Operation(summary = "projects.list.summary")
    @Parameter(name = "status", description = "projects.list.param.status.desc", in = ParameterIn.QUERY, schema = @Schema(allowableValues = {
            "LOCAL",
            "DELETED",
            "OPENED",
            "VIEWING_VERSION",
            "EDITING",
            "CLOSED"}))
    @Parameter(name = "repository", description = "projects.list.param.repository.desc", in = ParameterIn.QUERY)
    @Parameter(name = "dependsOn", description = "projects.list.param.depends-on.desc", in = ParameterIn.QUERY)
    @Parameter(name = "name", description = "projects.list.param.name.desc", in = ParameterIn.QUERY)
    @Parameter(name = "author", description = "projects.list.param.author.desc", in = ParameterIn.QUERY)
    @Parameter(name = "branch", description = "projects.list.param.branch.desc", in = ParameterIn.QUERY)
    @Parameter(name = "sort", description = "projects.list.param.sort.desc", in = ParameterIn.QUERY, schema = @Schema(allowableValues = {"name", "status", "updated"}))
    @Parameter(
            name = "include",
            description = "projects.list.param.include.desc",
            in = ParameterIn.QUERY,
            style = ParameterStyle.FORM,
            explode = Explode.TRUE,
            array = @ArraySchema(schema = @Schema(implementation = ProjectInclude.class)))
    @Parameter(name = "tags", description = "projects.list.param.tags.desc", in = ParameterIn.QUERY, style = ParameterStyle.FORM, schema = @Schema(implementation = Object.class), explode = Explode.TRUE)
    @JsonView(GenericView.Full.class)
    public ProjectsPageResponse getProjects(@Parameter(hidden = true) @RequestParam MultiValueMap<String, String> params,
                                                      @RequestParam(value = "status", required = false) List<ProjectStatus> statuses,
                                                      @RequestParam(value = "repository", required = false) List<String> repositories,
                                                      @RequestParam(value = "dependsOn", required = false) String dependsOn,
                                                      @RequestParam(value = "name", required = false) String name,
                                                      @RequestParam(value = "author", required = false) String author,
                                                      @RequestParam(value = "branch", required = false) String branch,
                                                      @RequestParam(value = "sort", required = false) @Nullable String sort,
                                                      @RequestParam(value = "include", required = false) List<ProjectInclude> includes,
                                                      @PaginationDefault Pageable page,
                                                      HttpServletRequest request) {
        var queryBuilder = ProjectCriteriaQuery.builder()
                .repositoryIds(repositories)
                .statuses(statuses)
                .name(name)
                .author(author)
                .branch(branch)
                .sort(sort)
                .includes(ProjectInclude.normalize(includes))
                .selection(fieldProjection.selectionOf(request));

        if (StringUtils.isNotEmpty(dependsOn)) {
            queryBuilder.dependsOn(ProjectIds.parse(dependsOn)
                    .orElseThrow(() -> new BadRequestException("projects.depends-on.invalid.message")));
        }

        var tagValues = new LinkedHashMap<String, Set<String>>();
        params.entrySet().stream()
                .filter(entry -> entry.getKey().startsWith(TAGS_PREFIX))
                .forEach(entry -> {
                    var tag = entry.getKey().substring(TAGS_PREFIX.length());
                    var values = new LinkedHashSet<String>();
                    entry.getValue().stream()
                            .filter(StringUtils::isNotBlank)
                            .forEach(values::add);
                    if (!values.isEmpty()) {
                        tagValues.put(tag, values);
                    }
                });
        queryBuilder.tagValues(tagValues);
        return projectService.getProjects(queryBuilder.build(), page);
    }

    @GetMapping("/{projectId}")
    @Operation(summary = "projects.get.summary", description = "projects.get.desc")
    @JsonView(GenericView.Detailed.class)
    public ProjectViewModel getProject(@ProjectId @PathVariable("projectId") RulesProject project,
                                       @Parameter(description = "projects.get.param.include.desc",
                                               style = ParameterStyle.FORM,
                                               explode = Explode.TRUE,
                                               array = @ArraySchema(schema = @Schema(implementation = ProjectInclude.class)))
                                       @RequestParam(value = "include", required = false) List<ProjectInclude> includes,
                                       HttpServletRequest request) {
        return projectService.getProject(project, includes, fieldProjection.selectionOf(request));
    }

    @DeleteMapping("/{projectId}")
    @Operation(summary = "projects.delete.summary")
    public void deleteProject(@ProjectId @PathVariable("projectId") RulesProject project,
                              @Parameter(description = "projects.delete.param.comment.desc")
                              @RequestParam(value = "comment", required = false)
                              @Size(max = CommentValidator.MAX_COMMENT_LENGTH,
                                      message = "{openl.constraints.comment.too-long.message}")
                              @Nullable String comment) {
        projectService.delete(project, comment);
    }

    @PatchMapping("/{projectId}")
    @Operation(summary = "projects.status.update.summary")
    public void updateProjectStatus(@ProjectId @PathVariable("projectId") RulesProject project,
                                    @Valid @RequestBody ProjectStatusUpdateModel request) {
        conflictsSessionHolder.requireResolved(project.getProjectId());
        var normalized = normalize(request);
        try {
            projectService.updateProjectStatus(project, normalized);
            if (normalized.status() != null
                    || normalized.branch() != null
                    || Boolean.TRUE.equals(normalized.save())
                    || normalized.comment() != null
                    || normalized.revision() != null) {
                getWebStudio().reset(project.getProjectId());
            }
        } catch (ProjectException e) {
            // The answer carries a code only, so without this the failure leaves no trace anywhere.
            log.error("Failed to update the status of project '{}'.", project.getName(), e);
            throw new ConflictException("project.status.update.failed.message");
        }
    }

    @DeleteMapping("/{projectId}/lock")
    @Operation(summary = "projects.unlock.summary")
    public void unlockProject(@ProjectId @PathVariable("projectId") RulesProject project) {
        projectService.unlockProject(project);
        getWebStudio().reset(project.getProjectId());
    }

    @PostMapping("/{projectId}/branches")
    @Operation(summary = "projects.branch.create.summary")
    public void createBranch(@ProjectId @PathVariable("projectId") RulesProject project,
                             @Valid @RequestBody CreateBranchModel request) {
        try {
            projectService.createBranch(project, request);
            getWebStudio().reset(project.getProjectId());
        } catch (ProjectException e) {
            throw new ConflictException("project.branch.create.failed.message").causedBy(e);
        }
    }

    @GetMapping("/{projectId}/repository-config")
    @Operation(summary = "projects.repository-config.get.summary", description = "projects.repository-config.get.desc")
    public RepositoryConfigModel getRepositoryConfig(@ProjectId @PathVariable("projectId") RulesProject project) {
        // Scoped to the project so that a user granted access to this project only — and not to the whole
        // repository — still gets the settings the project forms need. A project that lives only in the
        // workspace has no repository to be configured by.
        return project.isLocalOnly()
                ? RepositoryConfigModel.none()
                : repositoryConfigService.getConfig(project.getDesignRepository().getId());
    }

    @GetMapping("/{projectId}/history")
    @Operation(summary = "projects.history.list.summary", description = "projects.history.list.desc")
    @JsonView(UserInfoModel.View.Short.class)
    public PageResponse<ProjectRevision> getHistory(@ProjectId @PathVariable("projectId") RulesProject project,
                                                    @Parameter(description = "repo.param.branch-name.desc") @RequestParam(value = "branch", required = false) String branch,
                                                    @Parameter(description = "repo.param.search.desc") @RequestParam(value = "search", required = false) String search,
                                                    @Parameter(description = "repo.param.techRevs.desc") @RequestParam(value = "techRevs", required = false, defaultValue = "false") boolean techRevs,
                                                    @PaginationDefault Pageable page) throws IOException {
        return projectService.withCopySources(project,
                projectRevisionService.getProjectRevision(project, branch, search, techRevs, page));
    }

    @GetMapping("/{projectId}/branches")
    @Operation(summary = "projects.branch.list.summary")
    public List<ProjectBranchInfo> getBranches(@ProjectId @PathVariable("projectId") RulesProject project,
                                               @Parameter(description = "projects.branch.list.param.scope.desc")
                                               @RequestParam(value = "scope", required = false,
                                                       defaultValue = "project") BranchScope scope) {
        return projectService.getBranches(project, scope);
    }

    @DeleteMapping("/{projectId}/branches/{*branch}")
    @Operation(summary = "projects.branch.delete.summary", description = "projects.branch.delete.desc")
    public void deleteBranch(@ProjectId @PathVariable("projectId") RulesProject project,
                             @Parameter(description = "repo.param.branch-name.desc") @PathVariable("branch") String branch,
                             @Parameter(description = "projects.merge.param.force.desc")
                             @RequestParam(value = "force", required = false, defaultValue = "false") boolean force) {
        // Branch names may contain '/' (e.g. "project/user/date"), so the branch is captured as a trailing path
        // segment via {*branch}, which Spring exposes with a leading slash that must be removed.
        var branchName = branch.startsWith("/") ? branch.substring(1) : branch;
        if (StringUtils.isBlank(branchName)) {
            throw new BadRequestException("project.branch.name.empty.message");
        }
        projectService.deleteBranch(project, branchName, force);
        getWebStudio().reset(project.getProjectId());
    }

    @GetMapping("/{projectId}/tables")
    @Operation(summary = "projects.tables.list.summary")
    @Parameter(name = "kind", description = "projects.tables.list.param.kind.desc", in = ParameterIn.QUERY, schema = @Schema(implementation = String.class,
            allowableValues = {
                    "Rules",
                    "Spreadsheet",
                    "Datatype",
                    "Data",
                    "Test",
                    "TBasic",
                    "Column Match",
                    "Method",
                    "Run",
                    "Constants",
                    "Conditions",
                    "Actions",
                    "Returns",
                    "Environment",
                    "Properties",
                    "Other"
            }))
    @Parameter(name = "name", description = "projects.tables.list.param.name.desc", in = ParameterIn.QUERY)
    @Parameter(name = "module", description = "projects.tables.list.param.module.desc", in = ParameterIn.QUERY)
    @Parameter(name = "scope", description = "projects.tables.list.param.scope.desc", in = ParameterIn.QUERY,
            schema = @Schema(implementation = TableSearchScope.class))
    @Parameter(name = "header", description = "projects.tables.list.param.header.desc", in = ParameterIn.QUERY)
    @Parameter(name = "text", description = "projects.tables.list.param.text.desc", in = ParameterIn.QUERY)
    @Parameter(name = "properties", description = "projects.tables.list.param.properties.desc", in = ParameterIn.QUERY, style = ParameterStyle.FORM, schema = @Schema(implementation = Object.class), explode = Explode.TRUE)
    public PageResponse<SummaryTableView> getTables(@ProjectId @PathVariable("projectId") RulesProject project,
                                                    @Parameter(hidden = true) @RequestParam Map<String, String> params,
                                                    @RequestParam(value = "kind", required = false) Set<String> kinds,
                                                    @RequestParam(value = "name", required = false) String name,
                                                    @RequestParam(value = "module", required = false) String module,
                                                    @RequestParam(value = "scope", required = false) TableSearchScope scope,
                                                    @RequestParam(value = "header", required = false) String header,
                                                    @RequestParam(value = "text", required = false) String text,
                                                    @RequestParam(value = "includeOther", defaultValue = "false") @Parameter(description = "projects.tables.list.param.include-other.desc") boolean includeOther,
                                                    @RequestParam(value = "sort", defaultValue = "name") @Parameter(description = "projects.tables.list.param.sort.desc") TableSort sort,
                                                    @PaginationDefault Pageable page) {

        var queryBuilder = ProjectTableCriteriaQuery.builder()
                .kinds(kinds)
                .name(name)
                .module(module)
                .scope(scope)
                .header(header)
                .text(text)
                .includeOther(includeOther)
                .sort(sort);
        params.entrySet()
                .stream()
                .filter(entry -> entry.getKey().startsWith(PROPERTIES_PREFIX))
                .filter(entry -> StringUtils.isNotBlank(entry.getValue()))
                .forEach(entry -> {
                    var tag = entry.getKey().substring(PROPERTIES_PREFIX.length());
                    queryBuilder.property(tag, entry.getValue());
                });

        return projectService.getTables(project, queryBuilder.build(), page);
    }

    @Operation(summary = "projects.tables.create.summary", description = "projects.tables.create.desc")
    @Parameter(name = "projectId", description = "projects.param.project-id.desc", in = ParameterIn.PATH, required = true, schema = @Schema(implementation = String.class))
    @PostMapping("/{projectId}/tables")
    @ResponseStatus(HttpStatus.CREATED)
    public SummaryTableView createNewTable(@ProjectId @PathVariable("projectId") RulesProject project,
                                           @Valid @RequestBody CreateNewTableRequest request) throws ProjectException {
        var table = (TableView) request.table();
        return created(project, request.moduleName(),
                () -> new WrittenTable(projectService.createNewTable(project, request), table.name));
    }

    @Operation(summary = "projects.tables.copy.summary", description = "projects.tables.copy.desc")
    @Parameter(name = "projectId", description = "projects.param.project-id.desc", in = ParameterIn.PATH, required = true, schema = @Schema(implementation = String.class))
    @PostMapping("/{projectId}/tables/{tableId}/copy")
    @ResponseStatus(HttpStatus.CREATED)
    public SummaryTableView copyTable(@ProjectId @PathVariable("projectId") RulesProject project,
                                      @PathVariable("tableId") @Parameter(description = "project.table.id.desc") String tableId,
                                      @Valid @RequestBody CopyTableRequest request) throws ProjectException {
        return created(project, request.moduleName(), () -> projectService.copyTable(project, tableId, request));
    }

    /**
     * Runs a write of the session's workbooks and marks what it changed to be compiled again, before another write of
     * the session starts: marked after it, the recompile would reset the module that write is working in.
     *
     * @param intoAModuleOfItsOwn whether the write changed one module rather than what the project is made of
     */
    private <T extends @Nullable Object> T written(RulesProject project,
                                                   boolean intoAModuleOfItsOwn,
                                                   WorkbookWrites.Write<T, RuntimeException> write) {
        return openedProjectService.edit(project, () -> {
            var result = write.run();
            recompileWrittenModule(project, intoAModuleOfItsOwn);
            return result;
        });
    }

    /**
     * Writes a table, compiles the module again and reads the table back, before another write of the session
     * compiles the module again. The table is read by the id the write answers with, so a copy kept under the
     * source's name is told apart from it.
     *
     * <p>The module is compiled whatever the automatic-compilation setting says: a new table is found only in what
     * the compiler made of the module, and a table not found would be written again by a caller that retries.
     *
     * <p>A table written into a module that did not exist before — the write answers with no id — changes what the
     * project is made of, not just what one module holds, so the session is told to read the project again.
     *
     * <p>A table that is not found after the write is answered as a conflict, never as an empty answer: the table
     * may be in the module, and the caller is told to look.
     */
    private SummaryTableView created(RulesProject project, String moduleName,
                                     WorkbookWrites.Write<WrittenTable, ProjectException> write)
            throws ProjectException {
        return openedProjectService.edit(project, () -> {
            var written = write.run();
            if (written.id() != null) {
                getWebStudio().rebuildCurrentModule();
            } else {
                getWebStudio().reset(project.getProjectId());
            }
            var table = projectService.getCreatedTable(project, moduleName, written.id(), written.name());
            if (table == null) {
                throw new ConflictException("table.created.not-found.message");
            }
            return table;
        });
    }

    @GetMapping("/{projectId}/modules")
    @Operation(summary = "projects.modules.list.summary")
    public List<ModuleViewModel> getModules(@ProjectId @PathVariable("projectId") RulesProject project) {
        return projectService.getModules(project);
    }

    @GetMapping("/{projectId}/migration")
    @Operation(summary = "projects.migration.get.summary", description = "projects.migration.get.desc")
    public ProjectMigrationView getMigration(@ProjectId @PathVariable("projectId") RulesProject project) {
        return migrationService.migrationInfo(project);
    }

    @PostMapping("/{projectId}/migrate")
    @Operation(summary = "projects.migration.migrate.summary", description = "projects.migration.migrate.desc")
    public void migrate(@ProjectId @PathVariable("projectId") RulesProject project,
            @Parameter(description = "projects.migration.migrate.param.scope.desc") @RequestParam("scope") MigrationScope scope) {
        migrationService.migrate(project, scope);
        getWebStudio().reset(project.getProjectId());
    }

    @ChangesNothing
    @PostMapping("/{projectId}/modules/{moduleName}/compile")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "projects.modules.compile.summary", description = "projects.modules.compile.desc")
    public void compileModule(
            @ProjectId @PathVariable("projectId") RulesProject project,
            @PathVariable("moduleName") @Parameter(description = "projects.modules.param.module-name.desc")
            String moduleName,
            @RequestParam(value = "reset", defaultValue = "false")
            @Parameter(description = "projects.modules.compile.param.reset.desc") boolean reset) {
        projectService.compileModule(project, moduleName, reset);
    }

    @ChangesNothing
    @DeleteMapping("/{projectId}/modules/{moduleName}/compile")
    @Operation(summary = "projects.modules.compile.cancel.summary", description = "projects.modules.compile.cancel.desc")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void cancelModuleCompilation(
            @ProjectId @PathVariable("projectId") RulesProject project,
            @PathVariable("moduleName") @Parameter(description = "projects.modules.param.module-name.desc")
            String moduleName) {
        projectService.cancelModuleCompilation(project, moduleName);
    }

    @GetMapping("/{projectId}/modules/{moduleName}/sheets")
    @Operation(summary = "projects.modules.sheets.summary")
    public List<String> getModuleSheets(
            @ProjectId @PathVariable("projectId") RulesProject project,
            @PathVariable("moduleName") @Parameter(description = "projects.modules.param.module-name.desc")
            String moduleName) {
        return projectService.getModuleSheets(project, moduleName);
    }

    @GetMapping("/{projectId}/properties")
    @Operation(summary = "projects.properties.list.summary")
    public List<PropertyDefinitionView> getProperties(
            @ProjectId @PathVariable("projectId") RulesProject project,
            @RequestParam(value = "tableType", required = false)
            @Parameter(description = "projects.properties.list.param.table-type.desc")
            @Nullable String tableType) {
        return projectService.getProperties(project, tableType);
    }

    @GetMapping("/{projectId}/types")
    @Operation(summary = "projects.types.list.summary", description = "projects.types.list.desc")
    public List<ProjectTypeView> getTypes(@ProjectId @PathVariable("projectId") RulesProject project) {
        return projectService.getTypes(project);
    }

    @GetMapping("/{projectId}/tables/{tableId}")
    @Operation(summary = "projects.table.get.summary")
    public EditableTableView getTable(@ProjectId @PathVariable("projectId") RulesProject project,
                                      @PathVariable("tableId") @Parameter(description = "project.table.id.desc") String tableId,
                                      @RequestParam(value = "raw", defaultValue = "false") @Parameter(description = "projects.table.get.param.raw.desc") boolean raw,
                                      @RequestParam(value = "startRow", required = false) @Min(0) @Parameter(description = "projects.table.get.param.start-row.desc") Integer startRow,
                                      @RequestParam(value = "maxRows", required = false) @Min(1) @Parameter(description = "projects.table.get.param.max-rows.desc") Integer maxRows,
                                      @RequestParam(value = "cutMerges", defaultValue = "false") @Parameter(description = "projects.table.get.param.cut-merges.desc") boolean cutMerges,
                                      @RequestParam(value = "styles", defaultValue = "false") @Parameter(description = "projects.table.get.param.styles.desc") boolean styles,
                                      @RequestParam(value = "metaInfo", defaultValue = "false") @Parameter(description = "projects.table.get.param.meta-info.desc") boolean metaInfo,
                                      @RequestParam(value = "module", required = false) @Parameter(description = "projects.table.get.param.module.desc") String module,
                                      @RequestParam(value = "runState", defaultValue = "false") @Parameter(description = "projects.table.get.param.run-state.desc") boolean runState,
                                      HttpServletResponse response) {
        var view = raw
                ? projectService.getTableRaw(project, tableId, RawTableRead.builder()
                        .startRow(startRow)
                        .maxRows(maxRows)
                        .cutMerges(cutMerges)
                        .withStyles(styles)
                        .withMetaInfo(metaInfo)
                        .build(), module)
                : projectService.getTable(project, tableId, module);
        if (runState) {
            view.runState = projectService.getTableRunState(project, tableId, module);
        }
        // The version of the table read, which a write of the table names back in the If-Match header.
        response.setHeader(HttpHeaders.ETAG, EntityVersions.entityTag(view.version));
        return (EditableTableView) view;
    }

    @GetMapping("/{projectId}/tables/{tableId}/tests")
    @Operation(summary = "projects.table.tests.summary", description = "projects.table.tests.desc")
    public List<TableTestView> getTableTests(@ProjectId @PathVariable("projectId") RulesProject project,
                                             @PathVariable("tableId") String tableId,
                                             @RequestParam(value = "module", required = false)
                                             @Parameter(description = "projects.table.get.param.module.desc")
                                             String module) {
        return projectService.getTableTests(project, tableId, module);
    }

    @GetMapping("/{projectId}/tables/{tableId}/targets")
    @Operation(summary = "projects.table.targets.summary", description = "projects.table.targets.desc")
    public List<TableTargetView> getTableTargets(@ProjectId @PathVariable("projectId") RulesProject project,
                                                 @PathVariable("tableId") @Parameter(description = "project.table.id.desc") String tableId,
                                                 @RequestParam(value = "module", required = false)
                                                 @Parameter(description = "projects.table.get.param.module.desc")
                                                 String module) {
        return projectService.getTableTargets(project, tableId, module);
    }

    @GetMapping("/{projectId}/tables/{tableId}/properties")
    @Operation(summary = "projects.table.properties.summary", description = "projects.table.properties.desc")
    public TablePropertiesView getTableProperties(@ProjectId @PathVariable("projectId") RulesProject project,
                                                  @PathVariable("tableId") @Parameter(description = "project.table.id.desc") String tableId) {
        return projectService.getTableProperties(project, tableId);
    }

    @GetMapping("/{projectId}/tables/{tableId}/details")
    @Operation(summary = "projects.table.details.summary", description = "projects.table.details.desc")
    public TableDetailsView getTableDetails(@ProjectId @PathVariable("projectId") RulesProject project,
                                            @PathVariable("tableId") @Parameter(description = "project.table.id.desc")
                                            String tableId,
                                            @RequestParam(value = "module", required = false)
                                            @Parameter(description = "projects.table.get.param.module.desc")
                                            String module) {
        return projectService.getTableDetails(project, tableId, module);
    }

    /**
     * The end of editing the table, the other side of the GET that began it.
     *
     * <p>The table names the address, not the work: a project is held as one, so the table being put down is
     * the reader's way of saying which editor closed rather than something the release is about.
     */
    @ChangesNothing
    @DeleteMapping("/{projectId}/tables/{tableId}/editors")
    @Operation(summary = "projects.table.editors.stop.summary", description = "projects.table.editors.stop.desc")
    public void stopEditingTable(@ProjectId @PathVariable("projectId") RulesProject project,
                                 @SuppressWarnings("unused") @PathVariable("tableId")
                                 @Parameter(description = "project.table.id.desc") String tableId)
            throws ProjectException {
        projectService.stopEditing(project);
    }

    @GetMapping("/{projectId}/tables/{tableId}/editors")
    @Operation(summary = "projects.table.editors.summary", description = "projects.table.editors.desc")
    public TableEditorsView getTableEditors(@ProjectId @PathVariable("projectId") RulesProject project,
                                            @PathVariable("tableId") @Parameter(description = "project.table.id.desc")
                                            String tableId,
                                            @RequestParam(value = "startRow", required = false) @Min(0)
                                            @Parameter(description = "projects.table.get.param.start-row.desc")
                                            Integer startRow,
                                            @RequestParam(value = "maxRows", required = false) @Min(1)
                                            @Parameter(description = "projects.table.get.param.max-rows.desc")
                                            Integer maxRows,
                                            @RequestParam(value = "module", required = false)
                                            @Parameter(description = "projects.table.get.param.module.desc")
                                            String module) {
        return projectService.getTableEditors(project, tableId, startRow, maxRows, module);
    }

    @GetMapping(value = "/{projectId}/messages/{messageId}/stacktrace", produces = MediaType.TEXT_PLAIN_VALUE)
    @Operation(summary = "projects.message.stacktrace.summary", description = "projects.message.stacktrace.desc")
    public String getMessageStacktrace(@ProjectId @PathVariable("projectId") RulesProject project,
                                       @PathVariable("messageId")
                                       @Parameter(description = "projects.message.stacktrace.param.id.desc")
                                       long messageId,
                                       @RequestParam(value = "module", required = false)
                                       @Parameter(description = "projects.table.get.param.module.desc")
                                       String module) {
        return projectService.getMessageStacktrace(project, messageId, module);
    }

    @GetMapping("/{projectId}/tables/{tableId}/input")
    @Operation(summary = "projects.table.input.summary", description = "projects.table.input.desc")
    public TableInputView getTableInput(@ProjectId @PathVariable("projectId") RulesProject project,
                                        @PathVariable("tableId") @Parameter(description = "project.table.id.desc") String tableId,
                                        @RequestParam(value = "fromModule", required = false) @Parameter(description = "projects.table.input.param.from-module.desc") String fromModule) {
        var input = tableInputOf(project, tableId, fromModule);
        return tableInputService.describe(input.model(), input.table(), input.inModule(),
                input.objectMapper(), getInputSchemaGenerator(input.objectMapper()));
    }

    @GetMapping("/{projectId}/tables/{tableId}/input/cases")
    @Operation(summary = "projects.table.input-cases.summary", description = "projects.table.input-cases.desc")
    public PageResponse<TestCaseView> getTableInputCases(@ProjectId @PathVariable("projectId") RulesProject project,
                                                         @PathVariable("tableId") @Parameter(description = "project.table.id.desc") String tableId,
                                                         @RequestParam(value = "fromModule", required = false) @Parameter(description = "projects.table.input.param.from-module.desc") String fromModule,
                                                         @PaginationDefault(size = TEST_CASE_PAGE_SIZE) Pageable page) {
        var input = tableInputOf(project, tableId, fromModule);
        return tableInputService.listTestCases(input.model(), input.table(), input.inModule(),
                page, input.objectMapper(), getInputSchemaGenerator(input.objectMapper()));
    }

    @GetMapping("/{projectId}/tables/{tableId}/input/cases/{caseId}")
    @Operation(summary = "projects.table.input-case.summary", description = "projects.table.input-case.desc")
    public TestCaseView getTableInputCase(@ProjectId @PathVariable("projectId") RulesProject project,
                                          @PathVariable("tableId") @Parameter(description = "project.table.id.desc") String tableId,
                                          @PathVariable("caseId") @Parameter(description = "projects.table.input-case.param.case-id.desc") String caseId,
                                          @RequestParam(value = "fromModule", required = false) @Parameter(description = "projects.table.input.param.from-module.desc") String fromModule) {
        var input = tableInputOf(project, tableId, fromModule);
        return tableInputService.describeTestCase(input.model(), input.table(), input.inModule(),
                caseId, input.objectMapper(), getInputSchemaGenerator(input.objectMapper()));
    }

    /**
     * The table whose input is read, in the project compiled whole, or in the module named. A blank module name
     * means the whole project.
     */
    private TableInput tableInputOf(RulesProject project, String tableId, @Nullable String fromModule) {
        var moduleName = StringUtils.trimToNull(fromModule);
        var projectModel = projectService.openProject(project, moduleName).awaitCompiled();
        var objectMapper = objectMapperService.createObjectMapper();
        var table = RunnableTables.require(projectModel, tableId);
        return new TableInput(projectModel, table, moduleName != null, objectMapper);
    }

    /** A table whose input is read, the compiled project or module it is read in, and how its values are written. */
    private record TableInput(ProjectModel model, IOpenLTable table, boolean inModule, ObjectMapper objectMapper) {
    }

    @GetMapping("/{projectId}/tables/graph")
    @Operation(summary = "project.tables.graph.summary", description = "project.tables.graph.desc")
    public List<TableNodeView> getTablesGraph(@ProjectId @PathVariable("projectId") RulesProject project,
                                              @RequestParam(value = "module", required = false) @Parameter(description = "project.tables.graph.module.desc") String module,
                                              @RequestParam(value = "layer", defaultValue = "all") @Parameter(description = "project.tables.graph.layer.desc") GraphLayer layer) {
        // a blank `?module=` means the whole project, not a module named "" (which would fail to resolve)
        var moduleName = StringUtils.trimToNull(module);
        var model = projectService.openProject(project, moduleName).awaitCompiled();
        return graphService.buildProjectGraph(model, moduleName != null, layer);
    }

    @GetMapping("/{projectId}/tables/{tableId}/graph")
    @Operation(summary = "project.table.graph.summary", description = "project.table.graph.desc")
    public List<TableNodeView> getTableGraph(@ProjectId @PathVariable("projectId") RulesProject project,
                                             @PathVariable("tableId") @Parameter(description = "project.table.id.desc") String tableId,
                                             @RequestParam(value = "direction", defaultValue = "both") @Parameter(description = "project.table.graph.direction.desc") GraphDirection direction,
                                             @RequestParam(value = "depth", required = false) @Min(1) @Parameter(description = "project.table.graph.depth.desc") Integer depth) {
        var model = projectService.openProject(project).awaitCompiled();
        var table = StaleTableIds.tableOf(model, tableId);
        if (table == null) {
            throw new NotFoundException("table.message");
        }
        return graphService.buildTableGraph(model, table.getId(), direction, depth);
    }

    @GetMapping("/{projectId}/modules/graph")
    @Operation(summary = "project.modules.graph.summary", description = "project.modules.graph.desc")
    public ModuleGraphView getModulesGraph(@ProjectId @PathVariable("projectId") RulesProject project,
                                           @RequestParam(value = "module", required = false) @Parameter(description = "project.modules.graph.module.desc") @Nullable String module,
                                           @RequestParam(value = "direction", defaultValue = "both") @Parameter(description = "project.modules.graph.direction.desc") GraphDirection direction,
                                           @RequestParam(value = "depth", required = false) @Min(1) @Parameter(description = "project.modules.graph.depth.desc") @Nullable Integer depth) {
        var model = ProjectHandle.openCompiled(() -> projectService.openProject(project));
        var moduleName = StringUtils.trimToNull(module);
        return moduleName == null ? moduleGraphService.buildProjectGraph(model)
                : moduleGraphService.buildModuleGraph(model, moduleName, direction, depth);
    }

    @Operation(summary = "project.table.update.summary", description = "project.table.update.desc")
    @ApiResponse(responseCode = "200", description = "project.table.update.200.desc", headers = @Header(name = HttpHeaders.LOCATION, description = "header.location.desc"))
    @ApiResponse(responseCode = "204", description = "project.table.update.204.desc")
    @PutMapping("/{projectId}/tables/{tableId}")
    public ResponseEntity<TableIdView> updateTable(@ProjectId @PathVariable("projectId") RulesProject project,
                                                   @PathVariable("tableId") @Parameter(description = "project.table.id.desc") String tableId,
                                                   @Valid @RequestBody EditableTableView editTable,
                                                   @RequestParam(value = "module", required = false) @Parameter(description = "projects.table.get.param.module.desc") String module,
                                                   @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) @Parameter(description = "project.table.if-match.desc") @Nullable String ifMatch) {
        var newTableId = written(project,
                true,
                () -> projectService.updateTable(project, tableId, editTable, module,
                        EntityVersions.expectedVersion(ifMatch)));
        return tableWriteResponse(tableId, newTableId);
    }

    @Operation(summary = "project.table.append.summary", description = "project.table.append.desc")
    @ApiResponse(responseCode = "200", description = "project.table.append.200.desc", headers = @Header(name = HttpHeaders.LOCATION, description = "header.location.desc"))
    @ApiResponse(responseCode = "204", description = "project.table.append.204.desc")
    @PostMapping("/{projectId}/tables/{tableId}/lines")
    public ResponseEntity<TableIdView> appendTable(@ProjectId @PathVariable("projectId") RulesProject project,
                                                   @PathVariable("tableId") @Parameter(description = "project.table.id.desc") String tableId,
                                                   @Valid @RequestBody AppendTableView editTable,
                                                   @RequestParam(value = "module", required = false) @Parameter(description = "projects.table.get.param.module.desc") String module,
                                                   @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) @Parameter(description = "project.table.if-match.desc") @Nullable String ifMatch) {
        var newTableId = written(project,
                true,
                () -> projectService.appendTableLines(project, tableId, editTable, module,
                        EntityVersions.expectedVersion(ifMatch)));
        return tableWriteResponse(tableId, newTableId);
    }

    @Operation(summary = "project.table.actions.summary", description = "project.table.actions.desc")
    @ApiResponse(responseCode = "200", description = "project.table.actions.200.desc", headers = @Header(name = HttpHeaders.LOCATION, description = "header.location.desc"))
    @ApiResponse(responseCode = "204", description = "project.table.actions.204.desc")
    @PostMapping("/{projectId}/tables/{tableId}/actions")
    public ResponseEntity<TableIdView> editTableSource(@ProjectId @PathVariable("projectId") RulesProject project,
                                                       @PathVariable("tableId") @Parameter(description = "project.table.id.desc") String tableId,
                                                       @Valid @RequestBody RawTableSourceAction action,
                                                       @RequestParam(value = "module", required = false) @Parameter(description = "projects.table.get.param.module.desc") String module,
                                                       @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) @Parameter(description = "project.table.if-match.desc") @Nullable String ifMatch) {
        var newTableId = written(project,
                true,
                () -> projectService.editTableSource(project, tableId, List.of(action), module,
                        EntityVersions.expectedVersion(ifMatch)));
        return tableWriteResponse(tableId, newTableId);
    }

    @Operation(summary = "project.table.actions.batch.summary", description = "project.table.actions.batch.desc")
    @ApiResponse(responseCode = "200", description = "project.table.actions.200.desc", headers = @Header(name = HttpHeaders.LOCATION, description = "header.location.desc"))
    @ApiResponse(responseCode = "204", description = "project.table.actions.204.desc")
    @PostMapping("/{projectId}/tables/{tableId}/actions/batch")
    public ResponseEntity<TableIdView> editTableSourceBatch(@ProjectId @PathVariable("projectId") RulesProject project,
                                                            @PathVariable("tableId") @Parameter(description = "project.table.id.desc") String tableId,
                                                            @Valid @RequestBody RawTableSourceActions actions,
                                                            @RequestParam(value = "module", required = false) @Parameter(description = "projects.table.get.param.module.desc") String module,
                                                            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) @Parameter(description = "project.table.if-match.desc") @Nullable String ifMatch) {
        var newTableId = written(project,
                true,
                () -> projectService.editTableSource(project, tableId, actions.actions(), module,
                        EntityVersions.expectedVersion(ifMatch)));
        return tableWriteResponse(tableId, newTableId);
    }

    @Operation(summary = "project.format.summary", description = "project.format.desc")
    @ApiResponse(responseCode = "200", description = "project.format.200.desc")
    @PostMapping("/{projectId}/format")
    public TableFormatResultView formatProject(@ProjectId @PathVariable("projectId") RulesProject project) {
        // Every module of the project is formatted, so each is built again rather than the open one alone.
        return written(project, false, () -> projectService.formatProject(project));
    }

    @Operation(summary = "project.table.properties.update.summary", description = "project.table.properties.update.desc")
    @ApiResponse(responseCode = "200", description = "project.table.properties.update.200.desc", headers = @Header(name = HttpHeaders.LOCATION, description = "header.location.desc"))
    @ApiResponse(responseCode = "204", description = "project.table.properties.update.204.desc")
    @PatchMapping("/{projectId}/tables/{tableId}/properties")
    public ResponseEntity<TableIdView> updateTableProperties(@ProjectId @PathVariable("projectId") RulesProject project,
                                                             @PathVariable("tableId") @Parameter(description = "project.table.id.desc") String tableId,
                                                             @Valid @RequestBody TablePropertiesUpdate update,
                                                             @RequestParam(value = "module", required = false) @Parameter(description = "projects.table.get.param.module.desc") String module,
                                                             @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) @Parameter(description = "project.table.if-match.desc") @Nullable String ifMatch) {
        var newTableId = written(project,
                true,
                () -> projectService.updateTableProperties(project, tableId, update.properties(),
                        module, EntityVersions.expectedVersion(ifMatch)));
        return tableWriteResponse(tableId, newTableId);
    }

    @Operation(summary = "project.table.delete.summary", description = "project.table.delete.desc")
    @ApiResponse(responseCode = "204", description = "project.table.delete.204.desc")
    @DeleteMapping("/{projectId}/tables/{tableId}")
    public ResponseEntity<Void> deleteTable(@ProjectId @PathVariable("projectId") RulesProject project,
                                            @PathVariable("tableId") @Parameter(description = "project.table.id.desc") String tableId,
                                            @RequestParam(value = "module", required = false) @Parameter(description = "projects.table.get.param.module.desc") String module,
                                            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) @Parameter(description = "project.table.if-match.desc") @Nullable String ifMatch) {
        written(project, true, () -> {
            projectService.deleteTable(project, tableId, module, EntityVersions.expectedVersion(ifMatch));
            return null;
        });
        return ResponseEntity.noContent().build();
    }

    /**
     * Builds the response for a table write.
     * <p>
     * When the table ID is unchanged, returns 204 No Content with no headers. When the write renamed the table or changed
     * its {@code id} property, returns 200 OK with the new ID in the body and a Location header pointing to the table
     * resource under its new ID.
     *
     * @param requestedTableId table ID from the request path
     * @param currentTableId   table ID after the write
     * @return 204 response when the ID is unchanged, otherwise a 200 response carrying the new ID
     */
    private static ResponseEntity<TableIdView> tableWriteResponse(String requestedTableId, String currentTableId) {
        if (currentTableId.equals(requestedTableId)) {
            return ResponseEntity.noContent().build();
        }
        var requestUrl = ServletUriComponentsBuilder.fromCurrentRequestUri().build().toUriString();
        var tableUrl = requestUrl.substring(0, requestUrl.indexOf("/tables/")) + "/tables/" + currentTableId;
        return ResponseEntity.ok()
                .header(HttpHeaders.LOCATION, tableUrl)
                .body(new TableIdView(currentTableId));
    }

    @Operation(summary = "projects.tests.run.summary")
    @Parameter(name = "fromModule", description = "projects.tests.run.param.from-module.desc", in = ParameterIn.QUERY)
    @Parameter(name = "tableId", description = "projects.tests.run.param.table-id.desc", in = ParameterIn.QUERY)
    @Parameter(name = "testRanges", description = "projects.tests.run.param.test-ranges.desc", in = ParameterIn.QUERY)
    @ChangesNothing
    @PostMapping("/{projectId}/tests/run")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void runAllTests(@ProjectId @PathVariable("projectId") RulesProject project,
                            @RequestParam(value = "fromModule", required = false) String fromModule,
                            @RequestParam(value = "tableId", required = false) String tableId,
                            @RequestParam(value = "testRanges", required = false) String testRanges) {
        // The ranges name the cases of one test table, so they are refused without the table rather than ignored.
        if (StringUtils.isBlank(tableId) && StringUtils.isNotBlank(testRanges)) {
            throw new BadRequestException("tests.run.range.no-table.message");
        }
        // A blank `?fromModule=` means the whole project, not a module named "", the way the benchmark reads it.
        var moduleName = StringUtils.trimToNull(fromModule);
        var projectModel = projectService.openProject(project, moduleName).awaitCompiled();
        var currentOpenedModule = moduleName != null;
        // Refused before any run is cancelled or announced: a request refused leaves the run before it going,
        // and announces no run whose end nobody would hear.
        var table = StringUtils.isBlank(tableId) ? null : RunnableTables.require(projectModel, tableId);
        var testSuite = table == null ? null : testSuiteOf(projectModel, table, currentOpenedModule);
        if (testSuite != null && StringUtils.isNotBlank(testRanges)) {
            TestCaseRanges.requireKnownCases(testSuite, testRanges);
        }
        // Where the tested tables are written. It is worked out before the previous run is stopped, so a failure
        // here leaves that run going. The new run keeps it, so a test table of a project this one depends on is
        // opened there from its results.
        var modules = TableModules.ofWorkspaceAddressed(projectModel).detached();
        executionTestsResultRegistry.cancelIfAny();
        var projectId = project.getProjectId();
        var user = projectService.getUserWorkspace().getUser();
        CompletableFuture<TestRun> testTask;
        var format = objectMapperService.currentFormat();
        var mapper = testsSummaryMapper(project, modules, format);
        // A test table that has run is announced the way the screen reads the results, not written in full.
        Function<TestUnitsResults, TestCaseExecutionResult> announcement =
                testCase -> mapper.mapToTestCaseResult(testCase, TestExecutionSummaryQuery.lazy());
        if (table == null) {
            var listener = socketProjectAllTestsExecutionProgressListenerFactory.create(user, projectId, announcement);
            listener.onStatusChanged(TestExecutionStatus.PENDING);
            testTask = testsExecutorService.runAll(listener, projectModel, modules, currentOpenedModule);
        } else {
            var listener = socketProjectAllTestsExecutionProgressListenerFactory.create(user,
                    projectId,
                    tableId,
                    announcement);
            listener.onStatusChanged(TestExecutionStatus.PENDING);
            // A test table, and a run table with it, is run as it stands; any other table is run through the
            // test tables that cover it.
            if (testSuite == null && StringUtils.isBlank(testRanges)) {
                testTask = testsExecutorService.runAllForTable(listener, projectModel, modules, table,
                        currentOpenedModule);
            } else {
                testTask = testsExecutorService.runSingle(listener, projectModel, modules, table, testRanges,
                        currentOpenedModule);
            }
        }
        executionTestsResultRegistry.setTask(projectId, testTask, format);
        getWebStudio().keepTurnWhile(testTask, executionTestsResultRegistry.dropping(testTask));
    }

    @Operation(summary = "projects.tests.stop.summary", description = "projects.tests.stop.desc")
    @ApiResponse(responseCode = "204", description = "projects.tests.stop.204.desc")
    @ChangesNothing
    @DeleteMapping("/{projectId}/tests/run")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void stopTests(@ProjectId @PathVariable("projectId") RulesProject project) {
        executionTestsResultRegistry.cancel(project.getProjectId());
    }

    /** The test suite the table compiles to: a test table or a run table, or {@code null} for any other table. */
    private static @Nullable TestSuiteMethod testSuiteOf(ProjectModel projectModel,
                                                         IOpenLTable table,
                                                         boolean currentOpenedModule) {
        var uri = table.getUri();
        var method = currentOpenedModule ? projectModel.getOpenedModuleMethod(uri) : projectModel.getMethod(uri);
        return method instanceof TestSuiteMethod testSuiteMethod ? testSuiteMethod : null;
    }

    @Operation(summary = "projects.tests.summary.summary")
    @ApiResponse(responseCode = "404", description = "projects.tests.summary.404.desc")
    @ApiResponse(responseCode = "410", description = "execution.outdated.410.desc")
    @ApiResponse(responseCode = "202", description = "projects.tests.summary.202.desc",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ResultNotReadyView.class)))
    @ApiResponse(responseCode = "406", description = "projects.tests.summary.406.desc")
    @ApiResponse(
            responseCode = "200",
            description = "projects.tests.summary.200.desc",
            headers = {
                    @Header(name = HttpHeaders.CONTENT_DISPOSITION, description = "header.content-disposition.desc")

            },
            content = {
                    @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = TestsExecutionSummary.class)),
                    @Content(mediaType = APPLICATION_XLSX_MEDIATYPE, schema = @Schema(type = "string", format = "binary"))
            }
    )
    @GetMapping(value = "/{projectId}/tests/summary", produces = {MediaType.APPLICATION_JSON_VALUE, APPLICATION_XLSX_MEDIATYPE})
    // The endpoint answers with JSON, a workbook or a status, depending on the tests state and the Accept header.
    @SuppressWarnings("java:S1452")
    public ResponseEntity<?> getTestsSummary(@ProjectId @PathVariable("projectId") RulesProject project,
                                             @RequestParam(value = "failuresOnly", defaultValue = "false")
                                             @Parameter(description = "projects.tests.summary.param.failures-only.desc")
                                             boolean failuresOnly,
                                             @RequestParam(value = "failures", defaultValue = "" + TestExecutionSummaryQuery.DEFAULT_FAILURES)
                                             @Parameter(description = "projects.tests.summary.param.failures.desc")
                                             @Min(1)
                                             int failures,
                                             @RequestParam(value = "allFailures", defaultValue = "false")
                                             @Parameter(description = "projects.tests.summary.param.all-failures.desc")
                                             boolean allFailures,
                                             @RequestParam(value = "compoundResult", defaultValue = "false")
                                             @Parameter(description = "projects.tests.summary.param.compound-result.desc")
                                             boolean compoundResult,
                                             @RequestParam(value = "lazyValues", defaultValue = "false")
                                             @Parameter(description = "projects.tests.summary.param.lazy-values.desc")
                                             boolean lazyValues,
                                             @RequestParam(value = "tableId", required = false)
                                             @Parameter(description = "projects.tests.summary.param.table-id.desc")
                                             @Nullable String tableId,
                                             @PaginationDefault Pageable page,
                                             @Parameter(required = true, schema = @Schema(allowableValues = {MediaType.APPLICATION_JSON_VALUE, APPLICATION_XLSX_MEDIATYPE}))
                                             @RequestHeader(name = HttpHeaders.ACCEPT)
                                             String acceptMediaType) throws IOException {
        var completed = completedTests(project);
        if (MediaType.APPLICATION_JSON_VALUE.equalsIgnoreCase(acceptMediaType)) {
            if (completed.isEmpty()) {
                return ResultNotReadyView.accepted();
            }
            var run = completed.get().result();
            var mapper = testsSummaryMapper(project, run.modules(), completed.get().format());
            var query = new TestExecutionSummaryQuery(failuresOnly,
                    allFailures ? TestUnitsResults.ALL_FAILURES : failures,
                    compoundResult,
                    lazyValues);
            return ResponseEntity.ok(mapper.mapExecutionSummary(tablesOf(project, run, tableId), run.notRun(), query, page));
        } else if (APPLICATION_XLSX_MEDIATYPE.equalsIgnoreCase(acceptMediaType)) {
            // A client that asked for a workbook is told by the status alone: it did not ask for JSON.
            if (completed.isEmpty()) {
                return ResponseEntity.accepted().build();
            }
            // A case that gave back to free memory a value the workbook writes runs again while its row is written.
            var output = new ByteArrayOutputStream();
            var tables = tablesOf(project, completed.get().result(), tableId).toArray(new TestUnitsResults[0]);
            new TestResultExport().export(output, page.getPageSize(), tables);
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, WebTool.getContentDispositionValue("test-results.xlsx"))
                    .header(HttpHeaders.CONTENT_TYPE, APPLICATION_XLSX_MEDIATYPE)
                    .body(output.toByteArray());
        }
        return ResponseEntity.status(HttpStatus.NOT_ACCEPTABLE).build();
    }

    @Operation(summary = "projects.tests.case.summary", description = "projects.tests.case.desc")
    @ApiResponse(responseCode = "200", description = "projects.tests.case.200.desc",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = TestUnitExecutionResult.class)))
    @ApiResponse(responseCode = "404", description = "projects.tests.case.404.desc")
    @ApiResponse(responseCode = "410", description = "execution.outdated.410.desc")
    @ApiResponse(responseCode = "202", description = "projects.tests.summary.202.desc",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ResultNotReadyView.class)))
    @GetMapping("/{projectId}/tests/summary/{tableId}/cases/{caseId}")
    // The endpoint answers with another body while the result is not ready yet.
    @SuppressWarnings("java:S1452")
    public ResponseEntity<?> getTestCaseResult(
            @ProjectId @PathVariable("projectId") RulesProject project,
            @PathVariable("tableId") @Parameter(description = "projects.tests.case.param.table-id.desc") String tableId,
            @PathVariable("caseId") @Parameter(description = "projects.tests.case.param.case-id.desc") String caseId,
            @RequestParam(value = "includeSchema", defaultValue = "false")
            @Parameter(description = "projects.tests.case.param.include-schema.desc") boolean includeSchema) {

        var completed = completedTests(project);
        if (completed.isEmpty()) {
            return ResultNotReadyView.accepted();
        }
        var run = completed.get().result();
        var testCase = tableOf(project, run, tableId, caseId);
        var testUnit = caseOf(testCase, caseId);

        // What the case holds is held while it is written. A case that gave a value back to free memory runs again
        // for it, and what that returns is written and not kept.
        var held = RetainedTestUnit.heldValues(testUnit);
        var unit = testUnit instanceof RetainedTestUnit retained && held.stream().anyMatch(RetainedTestUnit::isReleased)
                ? retained.again()
                : testUnit;
        var answer = testsSummaryMapper(project, run.modules(), completed.get().format())
                .mapToTestUnitResult(testCase, unit, TestExecutionSummaryQuery.inFull(includeSchema));
        Reference.reachabilityFence(held);
        return ResponseEntity.ok(answer);
    }

    @Operation(summary = "projects.tests.case.lines.summary", description = "projects.tests.case.lines.desc")
    @ApiResponse(responseCode = "200", description = "projects.tests.case.lines.200.desc",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ValueLevel.class)))
    @ApiResponse(responseCode = "404", description = "projects.tests.case.lines.404.desc")
    @ApiResponse(responseCode = "410", description = "execution.outdated.410.desc")
    @ApiResponse(responseCode = "202", description = "projects.tests.summary.202.desc",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ResultNotReadyView.class)))
    @GetMapping("/{projectId}/tests/summary/{tableId}/cases/{caseId}/lines")
    // The endpoint answers with another body while the result is not ready yet.
    @SuppressWarnings("java:S1452")
    public ResponseEntity<?> getTestCaseLines(
            @ProjectId @PathVariable("projectId") RulesProject project,
            @PathVariable("tableId") @Parameter(description = "projects.tests.case.param.table-id.desc") String tableId,
            @PathVariable("caseId") @Parameter(description = "projects.tests.case.param.case-id.desc") String caseId,
            @RequestParam("of") @Parameter(description = "projects.tests.case.lines.param.of.desc") TestCaseValue of,
            @RequestParam(value = "index", defaultValue = "0")
            @Parameter(description = "projects.tests.case.lines.param.index.desc") @Min(0) int index,
            @RequestParam(value = "path", required = false)
            @Parameter(description = "projects.tests.case.lines.param.path.desc") @Nullable List<String> path,
            @RequestParam(value = "offset", defaultValue = "0")
            @Parameter(description = "projects.tests.case.lines.param.offset.desc") @Min(0) int offset,
            @RequestParam(value = "size", defaultValue = "100")
            @Parameter(description = "projects.tests.case.lines.param.size.desc") @Min(1) @Max(1000) int size) {

        var completed = completedTests(project);
        if (completed.isEmpty()) {
            return ResultNotReadyView.accepted();
        }
        var run = completed.get().result();
        var testUnit = caseOf(tableOf(project, run, tableId, caseId), caseId);
        // A value the case gave back to free memory is had by running the case again. The case holds it softly
        // again, so that the next level of it runs nothing.
        var root = valueOf(testUnit, of, index);
        if (RetainedTestUnit.isReleased(root) && testUnit instanceof RetainedTestUnit retained) {
            var ranAgain = retained.again();
            retained.holdAgain(ranAgain);
            root = valueOf(ranAgain, of, index);
        }
        var levels = run.levels(() -> new ExecutionValueLevels(completed.get().format().objectMapper()));
        var value = levels.at(root, path == null ? List.of() : path)
                .orElseThrow(() -> new NotFoundException("tests.execution.value.message"));
        return ResponseEntity.ok(levels.levelOf(value, offset, size));
    }

    /**
     * Keeps every segment of a path whole.
     *
     * <p>A list parameter given one value is split at its commas. A segment names a line, and the name of a line
     * can hold a comma, so a segment is taken as it came.
     */
    @InitBinder("path")
    public void keepPathSegmentsWhole(WebDataBinder binder) {
        binder.registerCustomEditor(List.class, new CustomCollectionEditor(List.class));
    }

    /** The test table of the run with the given id. */
    private TestUnitsResults tableOf(RulesProject project, TestRun run, String tableId, String caseId) {
        return tablesOf(project, run, tableId).stream()
                .findFirst()
                .orElseThrow(() -> new NotFoundException("tests.execution.case.message", caseId));
    }

    /**
     * The results of the test tables of the run, or of the test table with the given id alone.
     *
     * <p>An id that no test table of the run has leaves no results, unless a test table had it before a rename, as
     * {@link StaleTableIds} tells: the table is then found by the id it has now. A blank id is no filter.
     */
    private List<TestUnitsResults> tablesOf(RulesProject project, TestRun run, @Nullable String tableId) {
        if (StringUtils.isBlank(tableId)) {
            return run.tables();
        }
        var tables = tablesWithId(run, tableId);
        if (!tables.isEmpty() || !project.isOpened()) {
            return tables;
        }
        var current = StaleTableIds.currentIdOf(projectService.getProjectDescriptor(project).getProjectFolder(),
                tableId);
        return current.equals(tableId) ? tables : tablesWithId(run, current);
    }

    private static List<TestUnitsResults> tablesWithId(TestRun run, String tableId) {
        return run.tables().stream()
                .filter(candidate -> tableId.equals(candidate.getTestSuite().getTableId()))
                .toList();
    }

    /** The case of the test table with the given id. */
    private static ITestUnit caseOf(TestUnitsResults testCase, String caseId) {
        return testCase.getTestUnits().stream()
                .filter(candidate -> caseId.equals(candidate.getTest().getId()))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("tests.execution.case.message", caseId));
    }

    /**
     * A value of a case: what it returned, what it was given, or what a comparison had come out or expected.
     *
     * @throws NotFoundException when the case was given or compared nothing at that position
     */
    private static @Nullable Object valueOf(ITestUnit unit, TestCaseValue of, int index) {
        return switch (of) {
            case RESULT -> unit.getActualResult();
            case PARAMETER -> {
                var inputs = unit.getTest().getExecutionParams();
                if (index >= inputs.length) {
                    throw new NotFoundException("tests.execution.value.message");
                }
                yield inputs[index].getValue();
            }
            case ASSERTION, EXPECTED -> {
                var compared = unit.getComparisonResults();
                if (index >= compared.size()) {
                    throw new NotFoundException("tests.execution.value.message");
                }
                var comparison = compared.get(index);
                yield of == TestCaseValue.ASSERTION ? comparison.getActualValue() : comparison.getExpectedValue();
            }
        };
    }

    /**
     * The mapper that reads a test run of the given project.
     *
     * @param modules the modules the tested tables are written in, as the test run found them
     * @param format  how the project writes its results, as it was when the test run started
     */
    private TestsExecutionSummaryResponseMapper testsSummaryMapper(RulesProject project,
                                                                   TableModules modules,
                                                                   ResultFormat format) {
        return new TestsExecutionSummaryResponseMapper(format.objectMapper(), getSchemaGenerator(format.objectMapper()),
                format.namingStrategy(),
                modules,
                project.getProjectId().value());
    }

    /**
     * The results of the test run that has ended, for the project of the request.
     *
     * <p>Empty while the tests are still running: the request is accepted, and there is nothing to report until
     * they have ended. Answered so rather than refused, so a screen asking after the result raises no error.
     *
     * @throws NotFoundException when no test run is remembered for the project
     */
    private Optional<Completed<TestRun>> completedTests(RulesProject project) {
        return executionTestsResultRegistry.getCompleted(project.getProjectId(), "tests.execution.task.message");
    }

    /**
     * Trim incoming string fields and convert whitespace-only values to {@code null} so
     * downstream service logic can rely on null-vs-non-null checks instead of repeatedly
     * calling {@code isNotBlank} / {@code trimToNull}.
     */
    private static ProjectStatusUpdateModel normalize(ProjectStatusUpdateModel raw) {
        return raw.toBuilder()
                .branch(StringUtils.trimToNull(raw.branch()))
                .revision(StringUtils.trimToNull(raw.revision()))
                .comment(StringUtils.trimToNull(raw.comment()))
                .build();
    }
}
