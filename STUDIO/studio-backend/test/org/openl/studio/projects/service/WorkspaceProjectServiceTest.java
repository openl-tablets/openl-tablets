package org.openl.studio.projects.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentCaptor.forClass;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLTransientConnectionException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.cache.CacheManager;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;
import org.springframework.core.env.Environment;
import org.springframework.security.acls.domain.BasePermission;
import org.springframework.security.acls.domain.GrantedAuthoritySid;
import org.springframework.test.util.ReflectionTestUtils;

import org.openl.excel.parser.markdown.MarkdownGrid;
import org.openl.exception.OpenLRuntimeException;
import org.openl.message.OpenLErrorMessage;
import org.openl.message.OpenLFileMessage;
import org.openl.rules.common.ProjectException;
import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.lang.xls.XlsSheetSourceCodeModule;
import org.openl.rules.lang.xls.syntax.HeaderSyntaxNode;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.lang.xls.syntax.TableSyntaxNodeAdapter;
import org.openl.rules.lock.LockInfo;
import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.AProjectResource;
import org.openl.rules.project.abstraction.ChangedOutsideException;
import org.openl.rules.project.abstraction.LockEngine;
import org.openl.rules.project.abstraction.ProjectStatus;
import org.openl.rules.project.abstraction.RepositoryWriteException;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.project.impl.local.LocalRepository;
import org.openl.rules.project.impl.local.MetainfoRegistry;
import org.openl.rules.project.impl.local.ProjectState;
import org.openl.rules.project.instantiation.IDependencyLoader;
import org.openl.rules.project.instantiation.ReloadType;
import org.openl.rules.project.model.ExposedMethods;
import org.openl.rules.project.model.Module;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.repository.IgnoredPaths;
import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.BranchStatus;
import org.openl.rules.repository.api.FeaturesBuilder;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.Pageable;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.api.RepositoryDelegate;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.repository.file.FileSystemRepository;
import org.openl.rules.rest.acl.service.AclProjectsHelper;
import org.openl.rules.table.CompositeGrid;
import org.openl.rules.table.IGrid;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.IOpenLTable;
import org.openl.rules.table.xls.XlsSheetGridModel;
import org.openl.rules.ui.ProjectCompilationStatus;
import org.openl.rules.ui.ProjectModel;
import org.openl.rules.ui.ProjectTurns;
import org.openl.rules.ui.WebStudio;
import org.openl.rules.ui.WorkbookWrites;
import org.openl.rules.webstudio.dependencies.MavenDependencyResolver;
import org.openl.rules.webstudio.dependencies.WebStudioWorkspaceRelatedDependencyManager;
import org.openl.rules.webstudio.web.Props;
import org.openl.rules.webstudio.web.SearchScope;
import org.openl.rules.workspace.MultiUserWorkspaceManager;
import org.openl.rules.workspace.ProjectId;
import org.openl.rules.workspace.ProjectIds;
import org.openl.rules.workspace.WorkspaceUser;
import org.openl.rules.workspace.dtr.BranchedProject;
import org.openl.rules.workspace.dtr.BranchedProjectIndexService.IndexHealth;
import org.openl.rules.workspace.dtr.BranchedProjectIndexService.IndexState;
import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.rules.workspace.dtr.OutsideDefaultBranch;
import org.openl.rules.workspace.dtr.RepositoryProjects;
import org.openl.rules.workspace.lw.LocalWorkspace;
import org.openl.rules.workspace.lw.LocalWorkspaceManager;
import org.openl.rules.workspace.uw.UserWorkspace;
import org.openl.security.acl.permission.AclRole;
import org.openl.security.acl.repository.RepositoryAclService;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.studio.audit.model.AuditAction;
import org.openl.studio.audit.model.AuditEvent;
import org.openl.studio.audit.service.ProjectAuditor;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.ForbiddenException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.common.exception.PreconditionFailedException;
import org.openl.studio.common.model.GenericView;
import org.openl.studio.common.model.PageResponse;
import org.openl.studio.common.projection.FieldProjectionSupport;
import org.openl.studio.common.validation.BeanValidationProvider;
import org.openl.studio.projects.model.BranchScope;
import org.openl.studio.projects.model.CreateBranchModel;
import org.openl.studio.projects.model.ModuleViewModel;
import org.openl.studio.projects.model.ProjectBranchInfo;
import org.openl.studio.projects.model.ProjectDependencyConflictView;
import org.openl.studio.projects.model.ProjectInclude;
import org.openl.studio.projects.model.ProjectStatusUpdateModel;
import org.openl.studio.projects.model.project.status.CompileState;
import org.openl.studio.projects.model.project.status.ProjectStatusViewModel;
import org.openl.studio.projects.model.tables.CopyTableRequest;
import org.openl.studio.projects.model.tables.CreateNewTableRequest;
import org.openl.studio.projects.model.tables.EditableTableView;
import org.openl.studio.projects.model.tables.RawCellStyleInput;
import org.openl.studio.projects.model.tables.RawTableSourceAction;
import org.openl.studio.projects.model.tables.RawTableView;
import org.openl.studio.projects.model.tables.StyleTarget;
import org.openl.studio.projects.model.tables.SummaryTableView;
import org.openl.studio.projects.model.tables.TableKind;
import org.openl.studio.projects.model.tables.TableProperty;
import org.openl.studio.projects.model.tables.TableSearchScope;
import org.openl.studio.projects.model.tables.TableSort;
import org.openl.studio.projects.model.tables.TableTargetView;
import org.openl.studio.projects.model.tables.TableTestView;
import org.openl.studio.projects.service.history.ProjectHistoryService;
import org.openl.studio.projects.service.localization.LocalizationCache;
import org.openl.studio.projects.service.merge.ProjectsMergeLauncher;
import org.openl.studio.projects.service.project.compile.CompilationJob;
import org.openl.studio.projects.service.project.compile.CompilationJobRegistry;
import org.openl.studio.projects.service.project.compile.ModuleCompilationLauncher;
import org.openl.studio.projects.service.project.compile.ProjectHandle;
import org.openl.studio.projects.service.project.status.ProjectStatusMapper;
import org.openl.studio.projects.service.protection.ProtectedBranchBypassService;
import org.openl.studio.projects.service.tables.MarkdownTableFiles;
import org.openl.studio.projects.service.tables.StaleTableIds;
import org.openl.studio.projects.service.tables.SystemPropertiesService;
import org.openl.studio.projects.service.tables.TableCopyService;
import org.openl.studio.projects.service.tables.TableCreatorService;
import org.openl.studio.projects.service.tables.TableDetailsService;
import org.openl.studio.projects.service.tables.TablePropertiesService;
import org.openl.studio.projects.service.tables.TableRunStateService;
import org.openl.studio.projects.service.tables.TableTestProjects;
import org.openl.studio.projects.service.tables.TableVersionService;
import org.openl.studio.projects.service.tables.UploadFormatting;
import org.openl.studio.projects.service.tables.read.EditableTableReader;
import org.openl.studio.projects.service.tables.read.RawTableReader;
import org.openl.studio.projects.service.tables.read.SummaryTableReader;
import org.openl.studio.projects.service.tables.read.TableEditorsReader;
import org.openl.studio.projects.service.tables.write.TableWriterExecutor;
import org.openl.studio.projects.service.tables.write.TableWritersFactory;
import org.openl.studio.projects.validator.NewBranchValidator;
import org.openl.studio.projects.validator.ProjectStateValidator;
import org.openl.studio.repositories.model.ProjectRevision;
import org.openl.types.IOpenMethod;

class WorkspaceProjectServiceTest {

    @TempDir
    private Path tempDir;

    @Test
    void get_branches_marks_the_base_and_protected_ones_without_reading_commits() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var project = mock(RulesProject.class);
        var repository = mock(BranchRepository.class);
        var workspace = workspaceFor(project);

        when(project.isSupportsBranches()).thenReturn(true);
        when(project.getDesignRepository()).thenReturn(repository);
        when(repository.getId()).thenReturn("design");
        mockMembership(workspace, project, "main", "feature");
        var service = newService(acl, mock(ProtectedBranchBypassService.class), workspace);
        when(acl.isGranted(project, List.of(BasePermission.READ))).thenReturn(true);
        when(repository.getBaseBranch()).thenReturn("main");
        when(repository.isBranchProtected("main")).thenReturn(true);

        var result = service.getBranches(project, BranchScope.PROJECT);

        assertEquals(List.of("feature", "main"), result.stream().map(ProjectBranchInfo::name).toList());
        assertEquals(List.of(false, true), result.stream().map(ProjectBranchInfo::base).toList());
        assertEquals(List.of(false, true), result.stream().map(ProjectBranchInfo::protectedFlag).toList());
        verify(repository, never()).listBranches();
        verify(repository, never()).getBranchStatuses(any());
    }

    /**
     * A project created in its own branch is merged into the base branch, which has never held it, so the
     * merge target list covers the whole repository — see EPBDS-16410 and EPBDS-16411.
     */
    @Test
    void get_branches_of_the_repository_offers_a_branch_that_does_not_hold_the_project() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var project = mock(RulesProject.class);
        var repository = mock(BranchRepository.class);
        var workspace = workspaceFor(project);

        when(project.isSupportsBranches()).thenReturn(true);
        when(project.getDesignRepository()).thenReturn(repository);
        when(repository.getId()).thenReturn("design");
        mockMembership(workspace, project, "feature");
        var service = newService(acl, mock(ProtectedBranchBypassService.class), workspace);
        when(acl.isGranted(project, List.of(BasePermission.READ))).thenReturn(true);
        when(repository.getBaseBranch()).thenReturn("main");
        when(repository.listBranches()).thenReturn(List.of("main", "feature"));

        var result = service.getBranches(project, BranchScope.REPOSITORY);

        assertEquals(List.of("feature", "main"), result.stream().map(ProjectBranchInfo::name).toList());
        assertEquals(List.of(false, true), result.stream().map(ProjectBranchInfo::base).toList());
    }

    /**
     * The repository listing keeps the branch the project is on even when the repository cannot be read.
     */
    @Test
    void get_branches_of_the_repository_falls_back_to_the_branches_holding_the_project() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var project = mock(RulesProject.class);
        var repository = mock(BranchRepository.class);
        var workspace = workspaceFor(project);

        when(project.isSupportsBranches()).thenReturn(true);
        when(project.getDesignRepository()).thenReturn(repository);
        when(repository.getId()).thenReturn("design");
        mockMembership(workspace, project, "feature");
        var service = newService(acl, mock(ProtectedBranchBypassService.class), workspace);
        when(acl.isGranted(project, List.of(BasePermission.READ))).thenReturn(true);
        when(repository.getBaseBranch()).thenReturn("main");
        when(repository.listBranches()).thenThrow(new IOException("repository is unreachable"));

        var result = service.getBranches(project, BranchScope.REPOSITORY);

        assertEquals(List.of("feature"), result.stream().map(ProjectBranchInfo::name).toList());
    }

    @Test
    void get_project_omits_modules_by_default() throws Exception {
        var project = projectWithSimpleExcelModule();
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class),
                workspaceFor(project));

        var result = service.getProject(project);

        // The descriptor is resolved only on request, so it is absent by default.
        assertNull(result.descriptor);
    }

    @Test
    void get_project_tells_a_read_only_project_and_no_other() throws Exception {
        var project = projectWithSimpleExcelModule();
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class),
                workspaceFor(project));
        var json = new ObjectMapper().findAndRegisterModules().writerWithView(GenericView.Full.class);

        var editable = service.getProject(project);
        when(project.isReadOnly()).thenReturn(true);
        var readOnly = service.getProject(project);

        assertFalse(editable.readOnly);
        assertFalse(json.writeValueAsString(editable).contains("\"readOnly\""), "absent for a project to edit");
        assertTrue(readOnly.readOnly);
        assertTrue(json.writeValueAsString(readOnly).contains("\"readOnly\":true"));
    }

    @Test
    void get_project_tells_the_dependencies_compiled_from_maven_and_the_libraries() throws Exception {
        var project = projectWithSimpleExcelModule();
        var webStudio = mock(WebStudio.class);
        var maven = mock(MavenDependencyResolver.class);
        when(maven.isEnabled()).thenReturn(true);
        when(webStudio.getMavenDependencyResolver()).thenReturn(maven);
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class),
                workspaceFor(project), mock(ProjectStateValidator.class), webStudio);
        var resolver = resolverOf(service);
        var repository = repository();
        var open = branchProject(repository, "Open", "main");
        when(open.isOpened()).thenReturn(true);
        var closed = branchProject(repository, "Closed", "main");
        // Compiled with: the projects opened in the session, one the branch of the project does not hold included
        when(webStudio.getAllProjects()).thenReturn(List.of(descriptorNamed("Open"), descriptorNamed("Elsewhere")));
        when(resolver.getDependencies(project, true)).thenReturn(List.of(
                new ProjectDependency("Absent", null, false, "com.example:absent:1.0",
                        List.of(new ProjectDependency.Request("Other", "com.example:absent:2.0"))),
                new ProjectDependency("Closed", closed, false, "com.example:closed:1.0"),
                new ProjectDependency("Elsewhere", null, false, "com.example:elsewhere:1.0",
                        List.of(new ProjectDependency.Request("Other", "com.example:elsewhere:2.0"))),
                new ProjectDependency("Ghost", null, false, null),
                new ProjectDependency("Open", open, false, "com.example:open:1.0",
                        List.of(new ProjectDependency.Request("Other", "com.example:open:2.0")))));
        when(resolver.getLibraries(project)).thenReturn(List.of("org.example:lib:jar:1.0"));

        var result = service.getProject(project);

        var byName = result.dependencies.stream().collect(Collectors.toMap(dep -> dep.name, Function.identity()));
        assertTrue(byName.get("Absent").maven, "no project of the name: the archive is compiled");
        assertFalse(byName.get("Absent").missing, "an archive stands for the project");
        assertTrue(byName.get("Closed").maven, "a closed project: the archive is compiled");
        assertFalse(byName.get("Open").maven, "an open project is compiled itself");
        assertFalse(byName.get("Elsewhere").maven, "a project opened from another branch is compiled itself");
        assertEquals(List.of(), byName.get("Elsewhere").conflicts);
        assertEquals("com.example:open:1.0", byName.get("Open").mavenArtifact);
        assertEquals(List.of(new ProjectDependencyConflictView("Other", "com.example:absent:2.0")),
                byName.get("Absent").conflicts, "the archive compiled leaves the other version out");
        assertEquals(List.of(), byName.get("Open").conflicts, "the open project serves every version");
        assertTrue(byName.get("Ghost").missing);
        assertFalse(byName.get("Ghost").maven);
        assertEquals(List.of("org.example:lib:jar:1.0"), result.libraries);
    }

    private static ProjectDescriptor descriptorNamed(String name) {
        var descriptor = new ProjectDescriptor();
        descriptor.setName(name);
        return descriptor;
    }

    @Test
    void get_project_tells_no_maven_dependency_while_no_maven_repository_is_set() throws Exception {
        var project = projectWithSimpleExcelModule();
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class),
                workspaceFor(project));
        when(resolverOf(service).getDependencies(project, true)).thenReturn(List.of(
                new ProjectDependency("Absent", null, false, "com.example:absent:1.0")));

        var dependency = service.getProject(project).dependencies.getFirst();

        assertFalse(dependency.maven);
        assertTrue(dependency.missing);
    }

    @Test
    void branch_filter_matches_every_actual_project_branch_by_its_exact_name() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var project = projectWithSimpleExcelModule();
        when(project.isSupportsBranches()).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.READ))).thenReturn(true);
        var workspace = workspaceFor(project);
        mockMembership(workspace, project, "main", "feature/rates");
        var service = newService(acl, mock(ProtectedBranchBypassService.class), workspace);

        var matching = service.getProjects(
                ProjectCriteriaQuery.builder().branch("feature/rates").build(),
                Pageable.unpaged());
        var partial = service.getProjects(
                ProjectCriteriaQuery.builder().branch("rates").build(),
                Pageable.unpaged());
        var missing = service.getProjects(
                ProjectCriteriaQuery.builder().branch("other").build(),
                Pageable.unpaged());

        assertEquals(1, matching.getNumberOfElements());
        assertEquals(0, partial.getNumberOfElements());
        assertEquals(0, missing.getNumberOfElements());
    }

    /** A list that leaves out the dependencies and the libraries does not read the descriptors to build them. */
    @Test
    void list_reads_no_dependencies_or_libraries_the_selection_leaves_out() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var project = projectWithSimpleExcelModule();
        when(acl.isGranted(project, List.of(BasePermission.READ))).thenReturn(true);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), workspaceFor(project));
        var selection = new FieldProjectionSupport().parseSelection("name");

        service.getProjects(ProjectCriteriaQuery.builder().selection(selection).build(), Pageable.unpaged());

        verify(resolverOf(service), never()).getDependencies(any(), anyBoolean());
        verify(resolverOf(service), never()).getLibraries(any());
    }

    /** Each project of the list carries the summary of its own status, and only when the status is asked for. */
    @Test
    void list_embeds_the_status_summary_in_each_project_only_when_asked() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var project = projectWithSimpleExcelModule();
        when(acl.isGranted(project, List.of(BasePermission.READ))).thenReturn(true);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), workspaceFor(project));
        var statusMapper = (ProjectStatusMapper) ReflectionTestUtils.getField(service, "projectStatusMapper");
        var summary = ProjectStatusViewModel.builder().compileState(CompileState.IDLE).build();
        when(statusMapper.mapSummary(project)).thenReturn(summary);
        var withStatus = ProjectCriteriaQuery.builder().include(ProjectInclude.STATUS);
        var elsewhere = new FieldProjectionSupport().parseSelection("name");

        var listed = service.getProjects(withStatus.build(), Pageable.unpaged());
        var unasked = service.getProjects(ProjectCriteriaQuery.builder().build(), Pageable.unpaged());
        var leftOut = service.getProjects(withStatus.selection(elsewhere).build(), Pageable.unpaged());

        assertSame(summary, listed.getContent().iterator().next().compileStatus);
        assertNull(unasked.getContent().iterator().next().compileStatus);
        assertNull(leftOut.getContent().iterator().next().compileStatus);
        verify(statusMapper).mapSummary(project);
        verify(statusMapper, never()).map(project);
    }

    /** A page tells each repository of its projects once, by its id, and none of its projects carries its own. */
    @Test
    void list_tells_each_repository_once_apart_from_its_projects() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var repository = repository();
        var first = projectWithSimpleExcelModule();
        var second = project(repository, "Second", "Second");
        var local = project(repository, "Local", "Local");
        when(local.isLocalOnly()).thenReturn(true);
        when(acl.isGranted(any(RulesProject.class), eq(List.of(BasePermission.READ)))).thenReturn(true);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), workspaceFor(first, second, local));
        var leftOut = new FieldProjectionSupport().parseSelection("id,name,repository");

        var listed = service.getProjects(ProjectCriteriaQuery.builder().build(), Pageable.unpaged());
        var withoutRepositories = service.getProjects(ProjectCriteriaQuery.builder().selection(leftOut).build(),
                Pageable.unpaged());

        assertEquals(Set.of("design"), listed.getRepositories().keySet());
        var design = listed.getRepositories().get("design");
        assertEquals("Design", design.name());
        assertNotNull(design.features());
        assertTrue(listed.getContent().stream().allMatch(project -> project.repositoryInfo == null));
        assertTrue(withoutRepositories.getRepositories().isEmpty());
    }

    @Test
    void get_project_reports_the_repository_it_is_stored_in() throws Exception {
        var project = projectWithSimpleExcelModule();
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class),
                workspaceFor(project));

        var result = service.getProject(project);

        // The project names the repository by its id, which the repository it carries leaves out.
        assertEquals("design", result.repository);
        assertNotNull(result.repositoryInfo);
        assertEquals("Design", result.repositoryInfo.name());
        assertNotNull(result.repositoryInfo.features());
        assertTrue(result.repositoryInfo.features().comments());
    }

    @Test
    void get_project_reports_no_repository_for_a_local_only_project() throws Exception {
        var project = projectWithSimpleExcelModule();
        when(project.isLocalOnly()).thenReturn(true);
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class),
                workspaceFor(project));

        var result = service.getProject(project);

        assertNull(result.repositoryInfo);
    }

    @Test
    void get_project_reports_the_maven_repository_of_a_read_only_project() throws Exception {
        var project = projectWithSimpleExcelModule();
        when(project.isLocalOnly()).thenReturn(true);
        when(project.isReadOnly()).thenReturn(true);
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class),
                workspaceFor(project));

        var result = service.getProject(project);

        assertNotNull(result.repositoryInfo);
        assertEquals("Design", result.repositoryInfo.name());
        assertEquals("maven", result.repositoryInfo.type());
        assertNotNull(result.repositoryInfo.features());
    }

    /** A read-only project is named by its rules.xml, as the session opened it, so no folder is resolved again. */
    @Test
    void a_read_only_project_is_described_as_the_session_opened_it() {
        var project = project(repository(), "Domain", "domain-1.0.0");
        when(project.isOpened()).thenReturn(true);
        when(project.isLocalOnly()).thenReturn(true);
        when(project.isReadOnly()).thenReturn(true);
        var descriptor = new ProjectDescriptor();
        var webStudio = mock(WebStudio.class);
        when(webStudio.getProjectByName("design", "Domain")).thenReturn(descriptor);
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class),
                workspaceFor(project), mock(ProjectStateValidator.class), webStudio);

        assertSame(descriptor, service.findProjectDescriptor(project));
    }

    @Test
    void create_branch_waits_until_its_project_membership_is_published() throws Exception {
        var aclProjectsHelper = mock(AclProjectsHelper.class);
        var designTimeRepository = mock(DesignTimeRepository.class);
        var workspace = workspaceFor();
        when(workspace.getDesignTimeRepository()).thenReturn(designTimeRepository);
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class), workspace,
                mock(ProjectStateValidator.class), mock(WebStudio.class), aclProjectsHelper);
        var rawRepository = mock(BranchRepository.class);
        var repository = mock(BranchRepository.class, withSettings().extraInterfaces(RepositoryDelegate.class));
        when(((RepositoryDelegate) repository).getOriginal()).thenReturn(rawRepository);
        when(rawRepository.getId()).thenReturn("design");
        when(rawRepository.supports())
                .thenReturn(new FeaturesBuilder(rawRepository).setBranches(true).build());
        var project = mock(RulesProject.class);
        fillProject(project, repository, "PricingProject", "PricingProject");
        when(project.isSupportsBranches()).thenReturn(true);
        when(aclProjectsHelper.hasPermission(project, BasePermission.WRITE)).thenReturn(true);
        when(designTimeRepository.refreshBranch("design", "feature/rates"))
                .thenReturn(CompletableFuture.completedFuture(null));
        var branched = mock(BranchedProject.class);
        when(branched.entry("feature/rates"))
                .thenReturn(Optional.of(
                        new BranchedProject.BranchEntry(mock(AProject.class), mock(BranchStatus.class), null)));
        when(designTimeRepository.getBranchedProject("design", "PricingProject")).thenReturn(Optional.of(branched));
        var model = new CreateBranchModel();
        model.setBranch("feature/rates");
        model.setRevision("main");
        when(rawRepository.createRepositoryBranch("feature/rates", "main")).thenReturn("1f2e3d");

        service.createBranch(project, model);

        // The secured repository asks for a role on the whole repository, which a role on the project does not give.
        verify(rawRepository).createRepositoryBranch("feature/rates", "main");
        verify(repository, never()).createRepositoryBranch(anyString(), anyString());
        verify(designTimeRepository).refreshBranch("design", "feature/rates");

        model.setBranch("other/rates");
        when(aclProjectsHelper.hasPermission(project, BasePermission.WRITE)).thenReturn(false);
        assertThrows(ForbiddenException.class, () -> service.createBranch(project, model));
        verify(rawRepository, never()).createRepositoryBranch("other/rates", "main");
    }

    /** Another user created a branch with this name after the validation. The service must not use or delete it. */
    @Test
    void create_branch_leaves_a_branch_another_user_created_meanwhile() throws Exception {
        var aclProjectsHelper = mock(AclProjectsHelper.class);
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class),
                workspaceFor(), mock(ProjectStateValidator.class), mock(WebStudio.class), aclProjectsHelper);
        var repository = mock(BranchRepository.class);
        when(repository.getId()).thenReturn("design");
        when(repository.supports()).thenReturn(new FeaturesBuilder(repository).setBranches(true).build());
        var project = mock(RulesProject.class);
        fillProject(project, repository, "PricingProject", "PricingProject");
        when(project.isSupportsBranches()).thenReturn(true);
        when(aclProjectsHelper.hasPermission(project, BasePermission.WRITE)).thenReturn(true);
        var model = new CreateBranchModel();
        model.setBranch("feature/rates");
        model.setRevision("main");
        when(repository.createRepositoryBranch("feature/rates", "main")).thenReturn(null);

        var error = assertThrows(ConflictException.class, () -> service.createBranch(project, model));

        assertEquals("openl.error.409.project.branch.create.failed.message", error.getErrorCode());
        verify(repository, never()).deleteRepositoryBranch(anyString());
        verify(repository, never()).deleteRepositoryBranch(anyString(), anyString());
    }

    /** A branch cut from a commit where the folder is not a project could not be opened, so it is deleted again. */
    @Test
    void create_branch_deletes_a_branch_the_project_is_not_found_in() throws Exception {
        var aclProjectsHelper = mock(AclProjectsHelper.class);
        var designTimeRepository = mock(DesignTimeRepository.class);
        var workspace = workspaceFor();
        when(workspace.getDesignTimeRepository()).thenReturn(designTimeRepository);
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class), workspace,
                mock(ProjectStateValidator.class), mock(WebStudio.class), aclProjectsHelper);
        var rawRepository = mock(BranchRepository.class);
        var repository = mock(BranchRepository.class, withSettings().extraInterfaces(RepositoryDelegate.class));
        when(((RepositoryDelegate) repository).getOriginal()).thenReturn(rawRepository);
        when(rawRepository.getId()).thenReturn("design");
        when(rawRepository.supports()).thenReturn(new FeaturesBuilder(rawRepository).setBranches(true).build());
        var project = mock(RulesProject.class);
        fillProject(project, repository, "P16639", "P16639");
        when(project.isSupportsBranches()).thenReturn(true);
        when(aclProjectsHelper.hasPermission(project, BasePermission.WRITE)).thenReturn(true);
        when(designTimeRepository.refreshBranch("design", "b16639"))
                .thenReturn(CompletableFuture.completedFuture(null));
        when(designTimeRepository.refreshRepository("design")).thenReturn(CompletableFuture.completedFuture(null));
        when(designTimeRepository.getBranchedProject("design", "P16639")).thenReturn(Optional.empty());
        var model = new CreateBranchModel();
        model.setBranch("b16639");
        model.setRevision("master");
        when(rawRepository.createRepositoryBranch("b16639", "master")).thenReturn("1f2e3d");

        var error = assertThrows(ConflictException.class, () -> service.createBranch(project, model));

        assertEquals("openl.error.409.project.branch.not.project.message", error.getErrorCode());
        var messages = new ReloadableResourceBundleMessageSource();
        messages.setBasename("classpath:ValidationMessages");
        messages.setDefaultEncoding("UTF-8");
        assertEquals("""
                The branch is not created: the saved state of 'P16639' is not a project, so the project could\
                 not be opened in the branch. Save the project with its rules.xml first.""",
                messages.getMessage(error.getErrorCode(), error.getArgs(), Locale.ROOT));
        verify(rawRepository).createRepositoryBranch("b16639", "master");
        verify(rawRepository).deleteRepositoryBranch("b16639", "1f2e3d");
    }

    /** The texts a dependency gives lead to it: its id is found by the folder it is opened in, through others too. */
    @Test
    void finds_the_ids_of_the_opened_projects_a_project_depends_on() {
        var service = spy(newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class)));
        var dependencyResolver = (ProjectDependencyResolver) ReflectionTestUtils.getField(service,
                "projectDependencyResolver");
        var project = mock(RulesProject.class);
        var base = openedDependency(service, "BASE", "base");
        var common = openedDependency(service, "COMMON", "common");
        var closed = mock(RulesProject.class);
        when(dependencyResolver.getProjectDependencies(project)).thenReturn(List.of(base, closed));
        when(dependencyResolver.getProjectDependencies(base)).thenReturn(List.of(common, project));
        when(dependencyResolver.getProjectDependencies(common)).thenReturn(List.of(base));

        var ids = service.dependencyIdsOf(project);

        assertEquals(Map.of(Path.of("base"), "BASE", Path.of("common"), "COMMON"), ids);
    }

    private static RulesProject openedDependency(WorkspaceProjectService service, String id, String folder) {
        var dependency = mock(RulesProject.class);
        when(dependency.isOpened()).thenReturn(true);
        when(dependency.getProjectId()).thenReturn(new ProjectId(id));
        var descriptor = new ProjectDescriptor();
        descriptor.setProjectFolder(Path.of(folder));
        doReturn(descriptor).when(service).getProjectDescriptor(dependency);
        return dependency;
    }

    /** An opened project nobody compiled tells the warnings about its localization files, which need no compiling. */
    @Test
    void the_status_of_a_project_nobody_compiled_tells_the_warnings_of_its_localization_files() throws Exception {
        var project = projectWithSimpleExcelModule();
        when(project.isOpened()).thenReturn(true);
        var folder = Files.createDirectories(tempDir.resolve("PricingProject/i18n")).getParent();
        var model = mock(ProjectModel.class);
        when(model.getLocalizationCache()).thenReturn(new LocalizationCache());
        var webStudio = mock(WebStudio.class);
        when(webStudio.getModel()).thenReturn(model);
        var service = spy(newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class),
                workspaceFor(project), mock(ProjectStateValidator.class), webStudio));
        var descriptor = new ProjectDescriptor();
        descriptor.setProjectFolder(folder);
        doReturn(descriptor).when(service).findProjectDescriptor(project);
        doReturn(List.of()).when(service).localizationDependenciesOf(descriptor);
        var warning = new OpenLFileMessage("Message 'a' is written twice.", Path.of("i18n/message.properties"), 2,
                "a", "");
        doReturn(List.of(warning)).when(service).checkLocalization(descriptor);
        var statusMapper = (ProjectStatusMapper) ReflectionTestUtils.getField(service, "projectStatusMapper");
        var idle = ProjectStatusViewModel.builder().compileState(CompileState.IDLE).build();
        var checked = ProjectStatusViewModel.builder().compileState(CompileState.IDLE).build();
        when(statusMapper.map(project)).thenReturn(idle);
        when(statusMapper.withFileChecks(idle, List.of(warning), folder, true)).thenReturn(checked);

        var result = service.getProject(project, List.of(ProjectInclude.STATUS),
                new FieldProjectionSupport().parseSelection("compileStatus(compilation(messages(items)))"));

        assertSame(checked, result.compileStatus);
    }

    /** A project without localization files, or closed, is told as the compilation registry knows it. */
    @Test
    void the_status_of_a_project_without_localization_files_is_left_as_it_is() throws Exception {
        var project = projectWithSimpleExcelModule();
        var service = spy(newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class),
                workspaceFor(project)));
        var descriptor = new ProjectDescriptor();
        descriptor.setProjectFolder(tempDir.resolve("PricingProject"));
        doReturn(descriptor).when(service).findProjectDescriptor(project);
        var statusMapper = (ProjectStatusMapper) ReflectionTestUtils.getField(service, "projectStatusMapper");
        var idle = ProjectStatusViewModel.builder().compileState(CompileState.IDLE).build();
        when(statusMapper.mapSummary(project)).thenReturn(idle);
        var selection = new FieldProjectionSupport().parseSelection("compileStatus(compileState)");

        assertSame(idle, service.getProject(project, List.of(ProjectInclude.STATUS), selection).compileStatus);
        when(project.isOpened()).thenReturn(true);
        assertSame(idle, service.getProject(project, List.of(ProjectInclude.STATUS), selection).compileStatus);
        verify(service, never()).checkLocalization(any());
        verify(statusMapper, never()).withFileChecks(any(), any(), any(), anyBoolean());
    }

    /**
     * An opened project the session resolves no project in, such as a folder whose rules.xml was deleted, is still
     * told: there are no localization files to check (EPBDS-17252).
     */
    @Test
    void the_status_of_a_project_without_a_descriptor_is_left_as_it_is() throws Exception {
        var project = projectWithSimpleExcelModule();
        when(project.isOpened()).thenReturn(true);
        var webStudio = mock(WebStudio.class);
        var service = spy(newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class),
                workspaceFor(project), mock(ProjectStateValidator.class), webStudio));
        var statusMapper = (ProjectStatusMapper) ReflectionTestUtils.getField(service, "projectStatusMapper");
        var idle = ProjectStatusViewModel.builder().compileState(CompileState.IDLE).build();
        when(statusMapper.map(project)).thenReturn(idle);

        var result = service.getProject(project, List.of(ProjectInclude.STATUS),
                new FieldProjectionSupport().parseSelection("compileStatus(compilation(messages(items)))"));

        assertSame(idle, result.compileStatus);
        verify(service, never()).checkLocalization(any());
        assertThrows(NotFoundException.class, () -> service.getProjectDescriptor(project));
    }

    /** A local project whose folder holds neither rules.xml nor a workbook resolves no descriptor (EPBDS-17252). */
    @Test
    void a_local_project_whose_folder_holds_no_project_has_no_descriptor() throws Exception {
        Files.createDirectories(tempDir.resolve("EmptyProject"));
        var project = project(repository(), "EmptyProject", "EmptyProject");
        when(project.isOpened()).thenReturn(true);
        when(project.isLocalOnly()).thenReturn(true);
        var workspace = workspaceFor(project);
        var webStudio = mock(WebStudio.class);
        when(webStudio.getUserWorkspace()).thenReturn(workspace);
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class),
                workspace, mock(ProjectStateValidator.class), webStudio);

        assertNull(service.findProjectDescriptor(project));
    }

    /**
     * A revision a copy wrote names its source project by the id of the project of that name the user sees: the one
     * of the repository of the copy, or else the only one elsewhere (EPBDS-17171).
     */
    @Test
    void the_history_names_the_id_of_the_project_a_copy_was_made_from() {
        var copy = project(repository(), "Copy", "Copy");
        var near = project(repository(), "Source", "Source");
        when(near.getProjectId()).thenReturn(ProjectId.of("NEAR"));
        var otherRepository = mock(Repository.class);
        when(otherRepository.getId()).thenReturn("other");
        var far = project(otherRepository, "Source", "Source");
        when(far.getProjectId()).thenReturn(ProjectId.of("FAR"));
        var lonely = project(otherRepository, "Lonely", "Lonely");
        when(lonely.getProjectId()).thenReturn(ProjectId.of("LONELY"));
        var twin = project(otherRepository, "Twin", "Twin");
        var workspace = workspaceFor(copy);
        when(workspace.getProjectsByName("Source", false)).thenReturn(List.of(near, far));
        when(workspace.getProjectsByName("Lonely", false)).thenReturn(List.of(lonely));
        when(workspace.getProjectsByName("Twin", false)).thenReturn(List.of(twin, twin));
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class), workspace);
        var history = new PageResponse<>(List.of(copied("Source"), copied("Lonely"), copied("Twin"), copied("Gone"),
                ProjectRevision.builder().revisionNo("5").fullComment("Saved").build()), 0, 10);

        var sources = service.withCopySources(copy, history)
                .getContent()
                .stream()
                .map(ProjectRevision::sourceProjectId)
                .toList();

        assertEquals(Arrays.asList("NEAR", "LONELY", null, null, null), sources);
        var plain = new PageResponse<>(List.of(ProjectRevision.builder().revisionNo("1").build()), 0, 10);
        assertSame(plain, service.withCopySources(copy, plain));
    }

    private static ProjectRevision copied(String source) {
        return ProjectRevision.builder()
                .revisionNo(source)
                .fullComment("Copied from: " + source + ".")
                .commentParts(List.of("Copied from: ", source, "."))
                .build();
    }

    /** A field the answer leaves out is not built: the compile state alone skips the costly parts. */
    @Test
    void get_project_builds_only_the_fields_the_selection_keeps() throws Exception {
        var project = projectWithSimpleExcelModule();
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class),
                workspaceFor(project));
        var dependencyResolver = (ProjectDependencyResolver) ReflectionTestUtils.getField(service,
                "projectDependencyResolver");
        var statusMapper = (ProjectStatusMapper) ReflectionTestUtils.getField(service, "projectStatusMapper");
        var summary = ProjectStatusViewModel.builder().changedOnDisk(Boolean.TRUE).build();
        when(statusMapper.mapSummary(project)).thenReturn(summary);
        var includes = List.of(ProjectInclude.STATUS);

        var result = service.getProject(project, includes,
                new FieldProjectionSupport().parseSelection("compileStatus(compileState,changedOnDisk)"));

        assertEquals(summary, result.compileStatus);
        verify(dependencyResolver, never()).getDependsOnProject(project);
        verify(statusMapper, never()).map(project);

        when(statusMapper.map(project)).thenReturn(summary);
        service.getProject(project, includes,
                new FieldProjectionSupport().parseSelection("usedBy,compileStatus(compilation(messages(items)))"));
        verify(dependencyResolver).getDependsOnProject(project);
        verify(statusMapper).map(project);

        service.getProject(project, includes);
        verify(dependencyResolver, times(2)).getDependsOnProject(project);
        verify(statusMapper, times(2)).map(project);
    }

    @Test
    void get_project_resolves_modules_from_workspace_folder_when_requested() throws Exception {
        var project = projectWithSimpleExcelModule();
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class),
                workspaceFor(project));

        var result = service.getProject(project, List.of(ProjectInclude.DESCRIPTOR));

        assertEquals(List.of("Pricing"), result.descriptor.modules().stream().map(ModuleViewModel::name).toList());
        assertEquals(List.of("Pricing.xlsx"), result.descriptor.modules().stream().map(ModuleViewModel::path).toList());
    }

    @Test
    void get_project_skips_the_repository_read_when_the_workspace_answers_the_whole_descriptor() throws Exception {
        var projectFolder = tempDir.resolve("PricingProject");
        Files.createDirectories(projectFolder);
        Files.createFile(projectFolder.resolve("Pricing.xlsx"));
        Files.writeString(projectFolder.resolve("rules.xml"), """
                <project>
                    <comment>Pricing rules</comment>
                    <modules>
                        <module>
                            <name>Pricing</name>
                            <rules-root path="Pricing.xlsx"/>
                        </module>
                    </modules>
                    <properties-file-name-pattern>%lob%</properties-file-name-pattern>
                    <exposed-methods>
                        <include>*</include>
                    </exposed-methods>
                </project>
                """);
        var project = project(repository(), "PricingProject", "PricingProject");
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class),
                workspaceFor(project));

        var result = service.getProject(project, List.of(ProjectInclude.DESCRIPTOR));

        assertEquals(List.of("Pricing"), result.descriptor.modules().stream().map(ModuleViewModel::name).toList());
        // The workspace copy answers every descriptor field, so the repository is never listed.
        verify(project, never()).getArtefacts();
    }

    /** The Overview lists no workbook of an ignored folder under a pattern (EPBDS-17309). */
    @Test
    void a_pattern_matches_no_workbook_in_an_ignored_folder() throws Exception {
        var projectFolder = tempDir.resolve("PricingProject");
        Files.createDirectories(projectFolder.resolve(".mvn"));
        Files.createDirectories(projectFolder.resolve("target"));
        Files.createFile(projectFolder.resolve("Pricing.xlsx"));
        Files.createFile(projectFolder.resolve(".mvn/Hidden.xlsx"));
        Files.createFile(projectFolder.resolve("target/Build.xlsx"));
        // Every field is declared, so the workspace copy alone answers the descriptor and the repository is not read.
        Files.writeString(projectFolder.resolve("rules.xml"), """
                <project>
                    <comment>Pricing rules</comment>
                    <modules>
                        <module>
                            <rules-root path="**/*.xlsx"/>
                        </module>
                    </modules>
                    <properties-file-name-pattern>%lob%</properties-file-name-pattern>
                    <exposed-methods>
                        <include>*</include>
                    </exposed-methods>
                </project>
                """);
        var project = project(repository(), "PricingProject", "PricingProject");
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class),
                workspaceFor(project));
        var localRepository = new LocalRepository(tempDir, MetainfoRegistry.open(tempDir.resolve(".history")));
        localRepository.ignore(IgnoredPaths.of("**/.mvn/**, **/target/**"));
        when(project.getLocalRepository()).thenReturn(localRepository);

        var result = service.getProject(project, List.of(ProjectInclude.DESCRIPTOR));

        var pattern = result.descriptor.modules().getFirst();
        assertEquals("**/*.xlsx", pattern.path());
        assertEquals(List.of("Pricing.xlsx"), pattern.modules().stream().map(ModuleViewModel::path).toList());
    }

    @Test
    void get_projects_omits_modules_by_default() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var project = projectWithSimpleExcelModule();
        when(acl.isGranted(project, List.of(BasePermission.READ))).thenReturn(true);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), workspaceFor(project));

        var response = service.getProjects(ProjectCriteriaQuery.builder().build(), Pageable.unpaged());

        var result = response.getContent().iterator().next();
        assertNull(result.descriptor);
    }

    /** A list reads the pom.xml of the opened projects only; one project shown reads that of the closed ones too. */
    @Test
    void only_one_project_shown_reads_the_pom_of_a_closed_dependency() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var project = projectWithSimpleExcelModule();
        when(acl.isGranted(project, List.of(BasePermission.READ))).thenReturn(true);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), workspaceFor(project));
        var resolver = resolverOf(service);

        service.getProjects(ProjectCriteriaQuery.builder().build(), Pageable.unpaged());
        service.getProject(project);

        verify(resolver).getDependencies(project, false);
        verify(resolver).getDependencies(project, true);
    }

    /** A client asking for the status alone gets no dependencies, so no pom.xml of them is read. */
    @Test
    void a_status_alone_reads_no_dependency() throws Exception {
        var project = projectWithSimpleExcelModule();
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class),
                workspaceFor(project));
        var resolver = resolverOf(service);

        var result = service.getProject(project, List.of(), new FieldProjectionSupport().parseSelection("id,name"));

        verify(resolver, never()).getDependencies(eq(project), anyBoolean());
        assertTrue(result.dependencies == null || result.dependencies.isEmpty());
    }

    @Test
    void get_projects_tells_whether_the_default_branch_holds_each_project() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var held = projectWithSimpleExcelModule();
        var outside = project(repository(), "Outside", "Outside");
        when(held.isInDefaultBranch()).thenReturn(true);
        when(acl.isGranted(any(RulesProject.class), eq(List.of(BasePermission.READ)))).thenReturn(true);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), workspaceFor(held, outside));

        var response = service.getProjects(ProjectCriteriaQuery.builder().build(), Pageable.unpaged());

        var byName = response.getContent().stream().collect(Collectors.toMap(project -> project.name,
                project -> project.inDefaultBranch));
        assertEquals(Map.of("PricingProject", true, "Outside", false), byName);
    }

    @Test
    void get_projects_names_the_default_branch_only_for_projects_it_does_not_hold() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var held = projectWithSimpleExcelModule();
        var removed = project(repository(), "Removed", "Removed");
        var created = project(repository(), "Created", "Created");
        // Not listed by the design repository, as an open copy of a project deleted meanwhile: its origin is unknown.
        var unknown = project(repository(), "Unknown", "Unknown");
        when(held.isInDefaultBranch()).thenReturn(true);
        when(removed.getOutsideDefaultBranch())
                .thenReturn(new OutsideDefaultBranch("main", true));
        when(created.getOutsideDefaultBranch())
                .thenReturn(new OutsideDefaultBranch("main", false));
        when(acl.isGranted(any(RulesProject.class), eq(List.of(BasePermission.READ)))).thenReturn(true);
        var service = newService(acl, mock(ProtectedBranchBypassService.class),
                workspaceFor(held, removed, created, unknown));

        var response = service.getProjects(ProjectCriteriaQuery.builder().build(), Pageable.unpaged());

        var byName = response.getContent().stream().collect(Collectors.toMap(project -> project.name,
                project -> project.defaultBranch + "/" + project.removedFromDefaultBranch));
        assertEquals(Map.of("PricingProject", "null/false",
                        "Removed", "main/true",
                        "Created", "main/false",
                        "Unknown", "null/false"),
                byName);
    }

    @Test
    void get_projects_reports_cross_branch_index_health() {
        var workspace = workspaceFor();
        var repository = repository();
        var health = new IndexHealth(IndexState.INDEXING, Set.of(), null);
        when(workspace.getDesignTimeRepository().getRepositories()).thenReturn(List.of(repository));
        when(workspace.getDesignTimeRepository().getProjectIndexHealth("design")).thenReturn(Optional.of(health));
        var service = newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                workspace);

        var response = service.getProjects(ProjectCriteriaQuery.builder().build(), Pageable.unpaged());

        assertEquals(Map.of("design", health), response.getProjectIndexHealth());
    }

    @Test
    void get_projects_omits_ready_cross_branch_indexes() {
        var workspace = workspaceFor();
        var repository = repository();
        var health = new IndexHealth(IndexState.READY, Set.of(), null);
        when(workspace.getDesignTimeRepository().getRepositories()).thenReturn(List.of(repository));
        when(workspace.getDesignTimeRepository().getProjectIndexHealth("design")).thenReturn(Optional.of(health));
        var service = newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                workspace);

        var response = service.getProjects(ProjectCriteriaQuery.builder().build(), Pageable.unpaged());

        assertEquals(Map.of(), response.getProjectIndexHealth());
    }

    @Test
    void get_projects_resolves_modules_for_list_response_when_requested() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var project = projectWithSimpleExcelModule();
        when(acl.isGranted(project, List.of(BasePermission.READ))).thenReturn(true);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), workspaceFor(project));

        var response = service.getProjects(ProjectCriteriaQuery.builder()
                .include(ProjectInclude.DESCRIPTOR)
                .build(), Pageable.unpaged());

        var result = response.getContent().iterator().next();
        assertEquals(List.of("Pricing"), result.descriptor.modules().stream().map(ModuleViewModel::name).toList());
        assertEquals(List.of("Pricing.xlsx"), result.descriptor.modules().stream().map(ModuleViewModel::path).toList());
    }

    @Test
    void get_project_answers_a_declared_pattern_with_the_modules_it_matched() throws Exception {
        var project = closedProject("""
                <project>
                    <modules>
                        <module>
                            <name>Rules</name>
                            <rules-root path="rules/*.xlsx"/>
                        </module>
                    </modules>
                </project>
                """, "rules/Rating.xlsx");
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class));

        var result = service.getProject(project, List.of(ProjectInclude.DESCRIPTOR));

        // One declaration in rules.xml, one module in the answer, whatever the pattern matched.
        assertEquals(List.of("Rules"), result.descriptor.modules().stream().map(ModuleViewModel::name).toList());
        assertEquals(List.of("rules/*.xlsx"), result.descriptor.modules().stream().map(ModuleViewModel::path).toList());
        var matched = result.descriptor.modules().getFirst().modules();
        assertEquals(List.of("Rating"), matched.stream().map(ModuleViewModel::name).toList());
        assertEquals(List.of("rules/Rating.xlsx"), matched.stream().map(ModuleViewModel::path).toList());
        // The modules and sources come from the file, so neither is flagged as a default.
        assertFalse(result.descriptor.modulesDefault());
        assertTrue(result.descriptor.sourcesDefault());
    }

    /**
     * A project kept as an archive, as in an AWS S3 repository, is not filtered by the ignored paths, so the lock file
     * Excel leaves beside an open workbook reaches the listing: it matches the pattern by name but is no module.
     */
    @Test
    void get_project_matches_no_lock_file_of_excel_to_a_pattern() throws Exception {
        var project = closedProject("""
                <project>
                    <modules>
                        <module>
                            <name>Rules</name>
                            <rules-root path="rules/*.xlsx"/>
                        </module>
                    </modules>
                </project>
                """, "rules/Rating.xlsx", "rules/~$Rating.xlsx");
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class));

        var result = service.getProject(project, List.of(ProjectInclude.DESCRIPTOR));

        var matched = result.descriptor.modules().getFirst().modules();
        assertEquals(List.of("rules/Rating.xlsx"), matched.stream().map(ModuleViewModel::path).toList());
    }

    @Test
    void get_project_uses_default_module_patterns_when_workspace_folder_is_unavailable() throws Exception {
        var project = closedProject("""
                <project>
                    <name>DefaultModulesProject</name>
                </project>
                """, "rules/Pricing.xlsx", "tests/PricingTest.xlsx");
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class));

        var result = service.getProject(project, List.of(ProjectInclude.DESCRIPTOR));

        // A project that declares no module takes the two patterns every project has by default.
        assertEquals(List.of("rules/**/*.xlsx", "tests/**/*.xlsx"),
                result.descriptor.modules().stream().map(ModuleViewModel::path).toList());
        assertEquals(List.of("Pricing"),
                result.descriptor.modules().getFirst().modules().stream().map(ModuleViewModel::name).toList());
        assertEquals(List.of("PricingTest"),
                result.descriptor.modules().get(1).modules().stream().map(ModuleViewModel::name).toList());
        // The file declares neither modules nor sources, so both are the engine's defaults.
        assertTrue(result.descriptor.modulesDefault());
        assertEquals(List.of("groovy/", "lib/*.jar"), result.descriptor.sources());
        assertTrue(result.descriptor.sourcesDefault());
    }

    /** A project that is not opened names its workbooks of one name as the engine names them once it is opened. */
    @Test
    void get_project_names_workbooks_of_one_name_after_their_folders_when_workspace_folder_is_unavailable()
            throws Exception {
        var project = closedProject("""
                <project>
                    <name>VersionedProject</name>
                </project>
                """, "rules/FL/calc.xlsx", "rules/NY/calc.xlsx", "rules/Main.xlsx");
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class));

        var result = service.getProject(project, List.of(ProjectInclude.DESCRIPTOR));

        assertEquals(List.of("calc (FL)", "calc (NY)", "Main"),
                result.descriptor.modules().getFirst().modules().stream().map(ModuleViewModel::name).toList());
    }

    @Test
    void get_project_answers_a_pattern_only_with_the_files_it_matches() throws Exception {
        var project = closedProject("""
                <project>
                    <modules>
                        <module>
                            <rules-root path="*.xlsx"/>
                        </module>
                    </modules>
                </project>
                """, "Pricing.xlsx", "rules/Rating.xlsx");
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class));

        var result = service.getProject(project, List.of(ProjectInclude.DESCRIPTOR));

        assertEquals(List.of("*.xlsx"), result.descriptor.modules().stream().map(ModuleViewModel::path).toList());
        // The file in the folder below is out of the pattern's reach.
        assertEquals(List.of("Pricing.xlsx"),
                result.descriptor.modules().getFirst().modules().stream().map(ModuleViewModel::path).toList());
    }

    @Test
    void update_project_status_saves_modified_project_with_default_comment_when_save_requested_without_comment() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var webStudio = mock(WebStudio.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), null, projectStateValidator, webStudio);
        var project = mock(RulesProject.class);
        var fileData = mock(FileData.class);
        fillProject(project, repository(), "PricingProject", "PricingProject");
        when(project.isModified()).thenReturn(true);
        when(project.getFileData()).thenReturn(fileData);
        when(projectStateValidator.canSave(project)).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);

        service.updateProjectStatus(project, ProjectStatusUpdateModel.builder().save(true).build());

        verify(fileData).setComment("Project PricingProject is saved.");
        verify(webStudio).saveProject(project);
    }

    @Test
    void update_project_status_names_the_restored_revision_when_an_old_version_is_saved_without_comment()
            throws Exception {
        var acl = mock(RepositoryAclService.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var webStudio = mock(WebStudio.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), null, projectStateValidator, webStudio);
        var project = mock(RulesProject.class);
        var fileData = mock(FileData.class);
        fillProject(project, repository(), "PricingProject", "PricingProject");
        when(project.isModified()).thenReturn(true);
        when(project.isOpenedOtherVersion()).thenReturn(true);
        when(project.getFileData()).thenReturn(fileData);
        when(fileData.getAuthor()).thenReturn(new UserInfo("jdoe", null, "John Doe"));
        when(fileData.getModifiedAt()).thenReturn(Date.from(Instant.parse("2020-06-22T21:02:42Z")));
        when(projectStateValidator.canSave(project)).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);

        service.updateProjectStatus(project, ProjectStatusUpdateModel.builder().save(true).build());

        verify(fileData).setComment("Restored from revision of John Doe on 06/22/2020 09:02:42 PM.");
    }

    @Test
    void save_refuses_to_overwrite_files_changed_outside_studio() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var webStudio = mock(WebStudio.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), null, projectStateValidator, webStudio);
        var project = mock(RulesProject.class);
        fillProject(project, repository(), "PricingProject", "PricingProject");
        var fileData = mock(FileData.class);
        when(project.isModified()).thenReturn(true);
        when(project.getFileData()).thenReturn(fileData);
        when(projectStateValidator.canSave(project)).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        doThrow(new ChangedOutsideException(List.of("/pom.xml", "/rules/New.xlsx")))
                .when(webStudio).saveProject(project);
        var model = ProjectStatusUpdateModel.builder().save(true).build();

        var refused = assertThrows(ConflictException.class, () -> service.updateProjectStatus(project, model));

        assertEquals("openl.error.409.project.save.changed.outside.message", refused.getErrorCode());
        assertArrayEquals(new Object[]{"pom.xml, rules/New.xlsx"}, refused.getArgs());
    }

    @Test
    void save_refuses_a_project_its_files_no_longer_make_that_the_user_may_not_delete() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var aclProjectsHelper = mock(AclProjectsHelper.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var webStudio = mock(WebStudio.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), null, projectStateValidator, webStudio,
                aclProjectsHelper);
        var project = emptiedProject(acl, projectStateValidator);
        var model = ProjectStatusUpdateModel.builder().save(true).build();

        var refused = assertThrows(ConflictException.class, () -> service.updateProjectStatus(project, model));

        assertEquals("openl.error.409.project.save.deletes.message", refused.getErrorCode());
        verify(webStudio, never()).saveProject(project);
    }

    @Test
    void save_stores_a_project_its_files_no_longer_make_that_the_user_may_delete() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var aclProjectsHelper = mock(AclProjectsHelper.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var webStudio = mock(WebStudio.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), null, projectStateValidator, webStudio,
                aclProjectsHelper);
        var project = emptiedProject(acl, projectStateValidator);
        when(aclProjectsHelper.hasPermission(project, BasePermission.DELETE)).thenReturn(true);

        service.updateProjectStatus(project, ProjectStatusUpdateModel.builder().save(true).build());

        verify(webStudio).saveProject(project);
    }

    @Test
    void save_of_a_project_edited_in_place_writes_nothing_and_is_not_refused() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var webStudio = mock(WebStudio.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), null, projectStateValidator, webStudio,
                mock(AclProjectsHelper.class));
        var project = emptiedProject(acl, projectStateValidator);
        when(project.isInPlace()).thenReturn(true);

        service.updateProjectStatus(project, ProjectStatusUpdateModel.builder().save(true).build());

        verify(webStudio).saveProject(project);
    }

    /** An opened project the user may write, whose files no longer make it a project in its working copy. */
    private RulesProject emptiedProject(RepositoryAclService acl, ProjectStateValidator projectStateValidator) {
        var project = mock(RulesProject.class);
        fillProject(project, repository(), "PricingProject", "PricingProject");
        when(project.filesUnder()).thenReturn(List.of());
        when(project.isModified()).thenReturn(true);
        var fileData = mock(FileData.class);
        when(project.getFileData()).thenReturn(fileData);
        when(projectStateValidator.canSave(project)).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        return project;
    }

    @Test
    void save_names_the_repository_that_failed_to_store_the_project() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var webStudio = mock(WebStudio.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), null, projectStateValidator, webStudio);
        var project = savableProject(acl, projectStateValidator);
        // What a database repository answers when its database is down.
        var down = new IOException(new SQLTransientConnectionException("Connection is not available."));
        doThrow(new RepositoryWriteException(repository(), down)).when(webStudio).saveProject(project);
        var model = ProjectStatusUpdateModel.builder().save(true).build();

        var refused = assertThrows(ConflictException.class, () -> service.updateProjectStatus(project, model));

        assertEquals("openl.error.409.project.save.repository.failed.message", refused.getErrorCode());
        assertArrayEquals(new Object[]{"Design", "Connection is not available."}, refused.getArgs());
    }

    @Test
    void save_blames_no_repository_for_a_failure_of_the_workspace() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var webStudio = mock(WebStudio.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), null, projectStateValidator, webStudio);
        var project = savableProject(acl, projectStateValidator);
        var local = new ProjectException("Disk full", new IOException("Disk full"));
        doThrow(local).when(webStudio).saveProject(project);
        var model = ProjectStatusUpdateModel.builder().save(true).build();

        assertSame(local, assertThrows(ProjectException.class, () -> service.updateProjectStatus(project, model)));
    }

    private RulesProject savableProject(RepositoryAclService acl, ProjectStateValidator projectStateValidator) {
        var project = mock(RulesProject.class);
        fillProject(project, repository(), "PricingProject", "PricingProject");
        var fileData = mock(FileData.class);
        when(project.isModified()).thenReturn(true);
        when(project.getFileData()).thenReturn(fileData);
        when(projectStateValidator.canSave(project)).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        return project;
    }

    @Test
    void save_answers_once_the_project_index_publishes_the_saved_revision() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var webStudio = mock(WebStudio.class);
        var designTimeRepository = mock(DesignTimeRepository.class);
        when(designTimeRepository.refreshBranch("design", "feature/rates"))
                .thenReturn(CompletableFuture.completedFuture(null));
        var service = newService(acl, mock(ProtectedBranchBypassService.class), workspaceWith(designTimeRepository),
                projectStateValidator, webStudio);
        var project = savableProjectOnBranch(acl, projectStateValidator);

        service.updateProjectStatus(project, ProjectStatusUpdateModel.builder().save(true).build());

        var order = inOrder(webStudio, designTimeRepository);
        order.verify(webStudio).saveProject(project);
        order.verify(designTimeRepository).refreshBranch("design", "feature/rates");
    }

    @Test
    void save_reports_a_revision_the_project_index_did_not_publish() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var webStudio = mock(WebStudio.class);
        var designTimeRepository = mock(DesignTimeRepository.class);
        when(designTimeRepository.refreshBranch("design", "feature/rates"))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("The index is down")));
        var service = newService(acl, mock(ProtectedBranchBypassService.class), workspaceWith(designTimeRepository),
                projectStateValidator, webStudio);
        var project = savableProjectOnBranch(acl, projectStateValidator);
        var model = ProjectStatusUpdateModel.builder().save(true).build();

        var exception = assertThrows(ConflictException.class, () -> service.updateProjectStatus(project, model));

        assertEquals("openl.error.409.project.indexing.incomplete.message", exception.getErrorCode());
        verify(webStudio).saveProject(project);
    }

    @Test
    void update_project_status_tells_the_websocket_layer_after_a_successful_save() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var webStudio = mock(WebStudio.class);
        var eventPublisher = mock(ApplicationEventPublisher.class);
        var userWorkspace = mock(UserWorkspace.class);
        var user = mock(WorkspaceUser.class);
        when(userWorkspace.getUser()).thenReturn(user);
        when(user.getUserName()).thenReturn("jane");
        var service = newService(acl, mock(ProtectedBranchBypassService.class), userWorkspace, projectStateValidator,
                webStudio, mock(AclProjectsHelper.class), eventPublisher);
        var project = mock(RulesProject.class);
        var fileData = mock(FileData.class);
        fillProject(project, repository(), "PricingProject", "PricingProject");
        when(project.isModified()).thenReturn(true);
        when(project.getFileData()).thenReturn(fileData);
        when(projectStateValidator.canSave(project)).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);

        service.updateProjectStatus(project, ProjectStatusUpdateModel.builder().save(true).build());

        var captor = forClass(ProjectStateChangedEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertEquals("jane", captor.getValue().userName());
    }

    @Test
    void a_failing_notification_never_fails_the_action_it_reports() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var webStudio = mock(WebStudio.class);
        var eventPublisher = mock(ApplicationEventPublisher.class);
        doThrow(new IllegalStateException("broker down")).when(eventPublisher).publishEvent(any());
        var userWorkspace = mock(UserWorkspace.class);
        var user = mock(WorkspaceUser.class);
        when(userWorkspace.getUser()).thenReturn(user);
        when(user.getUserName()).thenReturn("jane");
        var service = newService(acl, mock(ProtectedBranchBypassService.class), userWorkspace, projectStateValidator,
                webStudio, mock(AclProjectsHelper.class), eventPublisher);
        var project = mock(RulesProject.class);
        var fileData = mock(FileData.class);
        fillProject(project, repository(), "PricingProject", "PricingProject");
        when(project.isModified()).thenReturn(true);
        when(project.getFileData()).thenReturn(fileData);
        when(projectStateValidator.canSave(project)).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);

        // The notification is advisory: the save must complete even when publishing it blows up.
        service.updateProjectStatus(project, ProjectStatusUpdateModel.builder().save(true).build());

        verify(webStudio).saveProject(project);
    }

    @Test
    void update_project_status_validates_generated_default_comment() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var webStudio = mock(WebStudio.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), null, projectStateValidator, webStudio);
        var project = mock(RulesProject.class);
        var fileData = mock(FileData.class);
        fillProject(project, repository(), "PricingProject", "PricingProject");
        when(project.isModified()).thenReturn(true);
        when(projectStateValidator.canSave(project)).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        when(project.getFileData()).thenReturn(fileData);
        Props.setEnvironment(commentValidationEnvironment());

        var model = ProjectStatusUpdateModel.builder().save(true).build();
        var exception = assertThrows(BadRequestException.class, () -> service.updateProjectStatus(project, model));

        assertEquals("openl.error.400.repo.invalid.comment.message", exception.getErrorCode());
        verify(webStudio, never()).saveProject(project);
    }

    @Test
    void delete_project_does_not_generate_comment_when_missing() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var aclProjectsHelper = mock(AclProjectsHelper.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var userWorkspace = userWorkspaceWithNonDirectoryParent();
        var webStudio = mock(WebStudio.class);
        var projectModel = mock(ProjectModel.class);
        when(webStudio.getModel()).thenReturn(projectModel);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), userWorkspace, projectStateValidator,
                webStudio, aclProjectsHelper);
        var project = mock(RulesProject.class);
        fillProject(project, repository(), "PricingProject", "PricingProject");
        when(aclProjectsHelper.hasPermission(project, BasePermission.DELETE)).thenReturn(true);
        when(projectStateValidator.canDelete(project)).thenReturn(true);

        service.delete(project, " ");

        verify(project).delete(null);
    }

    @Test
    void delete_project_names_the_repository_that_refused_the_deletion() throws Exception {
        var reason = "The Git server refused the changes. It does not let the user 'reader' write to the repository.";

        var refused = failedDeletion(new RepositoryWriteException(repository(), new IOException(reason)));

        assertEquals("openl.error.409.project.delete.repository.failed.message", refused.getErrorCode());
        assertArrayEquals(new Object[]{"Design", reason}, refused.getArgs());
    }

    @Test
    void delete_project_keeps_the_general_message_for_a_failure_of_the_workspace() throws Exception {
        var refused = failedDeletion(new ProjectException("Not possible to read the directory"));

        assertEquals("openl.error.409.project.delete.message", refused.getErrorCode());
    }

    /** Deletes a project the user may delete, whose deletion fails, and answers what the service tells about it. */
    private ConflictException failedDeletion(ProjectException failure) throws Exception {
        var aclProjectsHelper = mock(AclProjectsHelper.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var webStudio = mock(WebStudio.class);
        var projectModel = mock(ProjectModel.class);
        when(webStudio.getModel()).thenReturn(projectModel);
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class),
                userWorkspaceWithNonDirectoryParent(), projectStateValidator, webStudio, aclProjectsHelper);
        var project = mock(RulesProject.class);
        fillProject(project, repository(), "PricingProject", "PricingProject");
        when(aclProjectsHelper.hasPermission(project, BasePermission.DELETE)).thenReturn(true);
        when(projectStateValidator.canDelete(project)).thenReturn(true);
        doThrow(failure).when(project).delete(any());
        return assertThrows(ConflictException.class, () -> service.delete(project, null));
    }

    @Test
    void delete_project_names_in_the_audit_log_the_folder_the_project_had() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var aclProjectsHelper = mock(AclProjectsHelper.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var webStudio = mock(WebStudio.class);
        var projectModel = mock(ProjectModel.class);
        when(webStudio.getModel()).thenReturn(projectModel);
        var events = new ArrayList<>();
        var service = newService(acl, mock(ProtectedBranchBypassService.class), userWorkspaceWithNonDirectoryParent(),
                projectStateValidator, webStudio, aclProjectsHelper, events::add);
        var repository = repository();
        when(repository.supports()).thenReturn(new FeaturesBuilder(repository).setMappedFolders(true).build());
        var project = mock(RulesProject.class);
        fillProject(project, repository, "Pricing", "Pricing");
        // The repository no longer maps a deleted project, and answers its external name instead of its folder.
        var realPath = new AtomicReference<>("Lang2");
        when(project.getRealPath()).thenAnswer(invocation -> realPath.get());
        doAnswer(invocation -> {
            realPath.set("DESIGN/rules/Pricing:8f31");
            return null;
        }).when(project).delete(any());
        when(aclProjectsHelper.hasPermission(project, BasePermission.DELETE)).thenReturn(true);
        when(projectStateValidator.canDelete(project)).thenReturn(true);
        when(acl.getPath(project)).thenReturn("Lang2");
        when(acl.listPermissions("design", "Lang2")).thenReturn(
                Map.of(new GrantedAuthoritySid("Testers"), List.of(AclRole.VIEWER.getCumulativePermission())));

        service.delete(project, null);

        var audited = events.stream().filter(AuditEvent.class::isInstance).map(AuditEvent.class::cast).toList();
        assertEquals(List.of(AuditAction.PROJECT_DELETED, AuditAction.ROLE_REVOKED),
                audited.stream().map(AuditEvent::action).toList());
        audited.forEach(event -> assertEquals("Lang2", event.details().get("path")));
    }

    @Test
    void delete_project_closes_it_for_the_other_users_without_opening_their_workspaces() throws Exception {
        var workspacesRoot = Files.createDirectories(tempDir.resolve("workspaces"));
        Files.createDirectories(workspacesRoot.resolve("john"));
        Files.createDirectories(workspacesRoot.resolve("mary"));
        var localWorkspace = mock(LocalWorkspace.class);
        when(localWorkspace.getLocation()).thenReturn(workspacesRoot.resolve("user").toFile());
        var userWorkspace = mock(UserWorkspace.class);
        when(userWorkspace.getLocalWorkspace()).thenReturn(localWorkspace);
        var designRepository = mock(DesignTimeRepository.class);
        when(userWorkspace.getDesignTimeRepository()).thenReturn(designRepository);
        var aclProjectsHelper = mock(AclProjectsHelper.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var webStudio = mock(WebStudio.class);
        var model = mock(ProjectModel.class);
        when(webStudio.getModel()).thenReturn(model);
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class),
                userWorkspace, projectStateValidator, webStudio, aclProjectsHelper);
        var workspaces = (LocalWorkspaceManager) ReflectionTestUtils.getField(service, "localWorkspaceManager");
        // John has the project of the design repository opened; Mary has one of that name from another repository.
        var johns = localRepositoryWith("Pricing", "design");
        var marys = localRepositoryWith("Pricing", "other");
        when(workspaces.getRepository("john", "design")).thenReturn(johns);
        when(workspaces.getRepository("mary", "design")).thenReturn(marys);
        var project = mock(RulesProject.class);
        fillProject(project, repository(), "Pricing", "Pricing");
        when(aclProjectsHelper.hasPermission(project, BasePermission.DELETE)).thenReturn(true);
        when(projectStateValidator.canDelete(project)).thenReturn(true);

        service.delete(project, null);

        var deleted = forClass(FileData.class);
        verify(johns).delete(deleted.capture());
        assertEquals("Pricing", deleted.getValue().getName());
        verify(marys, never()).delete(any(FileData.class));
        verify(workspaces, never()).getWorkspace(any());
    }

    private static LocalRepository localRepositoryWith(String project, String repositoryId) {
        var state = mock(ProjectState.class);
        when(state.getRepositoryId()).thenReturn(repositoryId);
        var repository = mock(LocalRepository.class);
        when(repository.getProjectState(project)).thenReturn(state);
        return repository;
    }

    @Test
    void delete_project_ignores_comment_and_validation_when_repository_does_not_support_comments()
            throws Exception {
        var aclProjectsHelper = mock(AclProjectsHelper.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var userWorkspace = userWorkspaceWithNonDirectoryParent();
        var webStudio = mock(WebStudio.class);
        var projectModel = mock(ProjectModel.class);
        when(webStudio.getModel()).thenReturn(projectModel);
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class),
                userWorkspace, projectStateValidator, webStudio, aclProjectsHelper);
        var repository = repository();
        when(repository.supports()).thenReturn(new FeaturesBuilder(repository).setComments(false).build());
        var project = mock(RulesProject.class);
        fillProject(project, repository, "PricingProject", "PricingProject");
        when(aclProjectsHelper.hasPermission(project, BasePermission.DELETE)).thenReturn(true);
        when(projectStateValidator.canDelete(project)).thenReturn(true);
        Props.setEnvironment(commentValidationEnvironment());

        service.delete(project, "ignored comment");

        verify(project).delete(null);
    }

    @Test
    void delete_project_uses_original_repository_after_project_permission_check() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var aclProjectsHelper = mock(AclProjectsHelper.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var userWorkspace = userWorkspaceWithNonDirectoryParent();
        var user = mock(WorkspaceUser.class);
        when(userWorkspace.getUser()).thenReturn(user);
        var webStudio = mock(WebStudio.class);
        var projectModel = mock(ProjectModel.class);
        when(webStudio.getModel()).thenReturn(projectModel);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), userWorkspace, projectStateValidator,
                webStudio, aclProjectsHelper);
        var originalRepository = repository();
        var decoratedRepository =
                mock(Repository.class, withSettings().extraInterfaces(RepositoryDelegate.class));
        when(((RepositoryDelegate) decoratedRepository).getOriginal()).thenReturn(originalRepository);
        when(decoratedRepository.getId()).thenReturn("design");
        when(decoratedRepository.getName()).thenReturn("Design");
        when(decoratedRepository.supports())
                .thenReturn(new FeaturesBuilder(decoratedRepository).build());
        var project = mock(RulesProject.class);
        var fileData = new FileData();
        fileData.setName("PricingProject");
        fillProject(project, decoratedRepository, "PricingProject", "PricingProject");
        when(project.getFileData()).thenReturn(fileData);
        when(acl.getPath(project)).thenReturn("PricingProject");
        when(aclProjectsHelper.hasPermission(project, BasePermission.DELETE)).thenReturn(true);
        when(projectStateValidator.canDelete(project)).thenReturn(true);

        service.delete(project, "Delete PricingProject");

        var deletedData = forClass(FileData.class);
        verify(originalRepository).delete(deletedData.capture());
        assertEquals("PricingProject", deletedData.getValue().getName());
        assertEquals("Delete PricingProject", deletedData.getValue().getComment());
        verify(decoratedRepository, never()).delete(any(FileData.class));
        verify(project, never()).delete(any());
    }

    @Test
    void delete_project_rejects_invalid_comment() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var aclProjectsHelper = mock(AclProjectsHelper.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var userWorkspace = userWorkspaceWithNonDirectoryParent();
        var webStudio = mock(WebStudio.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), userWorkspace, projectStateValidator,
                webStudio, aclProjectsHelper);
        var project = mock(RulesProject.class);
        fillProject(project, repository(), "PricingProject", "PricingProject");
        when(aclProjectsHelper.hasPermission(project, BasePermission.DELETE)).thenReturn(true);
        when(projectStateValidator.canDelete(project)).thenReturn(true);
        Props.setEnvironment(commentValidationEnvironment());

        var exception = assertThrows(BadRequestException.class, () -> service.delete(project, null));

        assertEquals("openl.error.400.repo.invalid.comment.message", exception.getErrorCode());
        verify(project, never()).delete(any());
    }

    @ParameterizedTest
    @CsvSource({
            "PricingProject, true",
            "PricingProject/module, true",
            "OtherProject, false"
    })
    void delete_project_cleans_acl_only_when_no_surviving_branch_uses_covered_path(String survivingAclPath,
                                                                                  boolean keepAcl) throws Exception {
        var acl = mock(RepositoryAclService.class);
        var aclProjectsHelper = mock(AclProjectsHelper.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var workspaceManager = mock(MultiUserWorkspaceManager.class);
        var designTimeRepository = mock(DesignTimeRepository.class);
        var userWorkspace = userWorkspaceWithNonDirectoryParent();
        when(userWorkspace.getDesignTimeRepository()).thenReturn(designTimeRepository);
        var webStudio = mock(WebStudio.class);
        var projectModel = mock(ProjectModel.class);
        when(webStudio.getModel()).thenReturn(projectModel);
        var service = newDeleteService(
                acl,
                userWorkspace,
                projectStateValidator,
                webStudio,
                aclProjectsHelper,
                workspaceManager);
        var repository = mock(BranchRepository.class);
        when(repository.getId()).thenReturn("design");
        when(repository.getBranch()).thenReturn("feature/rates");
        when(repository.supports())
                .thenReturn(new FeaturesBuilder(repository).setBranches(true).build());
        var project = mock(RulesProject.class);
        fillProject(project, repository, "PricingProject", "PricingProject");
        when(project.getDesignProjectName()).thenReturn("PricingProject:8f31");
        when(project.getBranch()).thenReturn("feature/rates");
        when(aclProjectsHelper.hasPermission(project, BasePermission.DELETE)).thenReturn(true);
        when(projectStateValidator.canDelete(project)).thenReturn(true);
        when(designTimeRepository.refreshBranch("design", "feature/rates"))
                .thenReturn(CompletableFuture.completedFuture(null));
        // The index lists every branch of the repository, those the caller cannot read too.
        var survivingProject = mock(AProject.class);
        when(designTimeRepository.getProjectsInAllBranches("design"))
                .thenReturn(new RepositoryProjects(List.of(survivingProject), true));
        when(acl.getPath(project)).thenReturn("PricingProject");
        var survivingData = new FileData();
        survivingData.setName(survivingAclPath);
        when(survivingProject.getFileData()).thenReturn(survivingData);

        service.delete(project, null);

        verify(designTimeRepository).refreshBranch("design", "feature/rates");
        verify(designTimeRepository).getProjectsInAllBranches("design");
        if (keepAcl) {
            verify(acl, never()).deleteAcl("design", "PricingProject");
        } else {
            verify(acl).deleteAcl("design", "PricingProject");
        }
        verify(workspaceManager).refreshWorkspaces();
    }

    @Test
    void delete_project_removes_acl_after_the_last_branch_entry_disappears() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var aclProjectsHelper = mock(AclProjectsHelper.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var designTimeRepository = mock(DesignTimeRepository.class);
        var userWorkspace = userWorkspaceWithNonDirectoryParent();
        when(userWorkspace.getDesignTimeRepository()).thenReturn(designTimeRepository);
        var webStudio = mock(WebStudio.class);
        var projectModel = mock(ProjectModel.class);
        when(webStudio.getModel()).thenReturn(projectModel);
        var service = newDeleteService(
                acl,
                userWorkspace,
                projectStateValidator,
                webStudio,
                aclProjectsHelper,
                mock(MultiUserWorkspaceManager.class));
        var repository = mock(BranchRepository.class);
        when(repository.getId()).thenReturn("design");
        when(repository.getBranch()).thenReturn("feature/rates");
        when(repository.supports())
                .thenReturn(new FeaturesBuilder(repository).setBranches(true).build());
        var project = mock(RulesProject.class);
        fillProject(project, repository, "PricingProject", "PricingProject");
        when(project.getBranch()).thenReturn("feature/rates");
        when(aclProjectsHelper.hasPermission(project, BasePermission.DELETE)).thenReturn(true);
        when(projectStateValidator.canDelete(project)).thenReturn(true);
        when(designTimeRepository.refreshBranch("design", "feature/rates"))
                .thenReturn(CompletableFuture.completedFuture(null));
        when(designTimeRepository.getProjectsInAllBranches("design"))
                .thenReturn(new RepositoryProjects(List.of(), true));
        when(acl.getPath(project)).thenReturn("PricingProject");

        service.delete(project, null);

        verify(acl).deleteAcl("design", "PricingProject");
    }

    @Test
    void delete_project_keeps_acl_while_the_repository_is_not_indexed_whole() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var aclProjectsHelper = mock(AclProjectsHelper.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var designTimeRepository = mock(DesignTimeRepository.class);
        var userWorkspace = userWorkspaceWithNonDirectoryParent();
        when(userWorkspace.getDesignTimeRepository()).thenReturn(designTimeRepository);
        var webStudio = mock(WebStudio.class);
        var projectModel = mock(ProjectModel.class);
        when(webStudio.getModel()).thenReturn(projectModel);
        var service = newDeleteService(
                acl,
                userWorkspace,
                projectStateValidator,
                webStudio,
                aclProjectsHelper,
                mock(MultiUserWorkspaceManager.class));
        var repository = mock(BranchRepository.class);
        when(repository.getId()).thenReturn("design");
        when(repository.getBranch()).thenReturn("feature/rates");
        when(repository.supports())
                .thenReturn(new FeaturesBuilder(repository).setBranches(true).build());
        var project = mock(RulesProject.class);
        fillProject(project, repository, "PricingProject", "PricingProject");
        when(project.getBranch()).thenReturn("feature/rates");
        when(aclProjectsHelper.hasPermission(project, BasePermission.DELETE)).thenReturn(true);
        when(projectStateValidator.canDelete(project)).thenReturn(true);
        when(designTimeRepository.refreshBranch("design", "feature/rates"))
                .thenReturn(CompletableFuture.completedFuture(null));
        // A branch the index failed to read may still hold the project.
        when(designTimeRepository.getProjectsInAllBranches("design")).thenReturn(RepositoryProjects.UNKNOWN);
        when(acl.getPath(project)).thenReturn("PricingProject");

        service.delete(project, null);

        verify(acl, never()).deleteAcl("design", "PricingProject");
    }

    @Test
    void delete_project_keeps_acl_and_reports_an_incomplete_failed_branch_refresh() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var aclProjectsHelper = mock(AclProjectsHelper.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var workspaceManager = mock(MultiUserWorkspaceManager.class);
        var designTimeRepository = mock(DesignTimeRepository.class);
        var userWorkspace = userWorkspaceWithNonDirectoryParent();
        when(userWorkspace.getDesignTimeRepository()).thenReturn(designTimeRepository);
        var webStudio = mock(WebStudio.class);
        var projectModel = mock(ProjectModel.class);
        when(webStudio.getModel()).thenReturn(projectModel);
        var service = newDeleteService(
                acl,
                userWorkspace,
                projectStateValidator,
                webStudio,
                aclProjectsHelper,
                workspaceManager);
        var repository = mock(BranchRepository.class);
        when(repository.getId()).thenReturn("design");
        when(repository.getBranch()).thenReturn("feature/rates");
        when(repository.supports())
                .thenReturn(new FeaturesBuilder(repository).setBranches(true).build());
        var project = mock(RulesProject.class);
        fillProject(project, repository, "PricingProject", "PricingProject");
        when(project.getBranch()).thenReturn("feature/rates");
        when(aclProjectsHelper.hasPermission(project, BasePermission.DELETE)).thenReturn(true);
        when(projectStateValidator.canDelete(project)).thenReturn(true);
        when(designTimeRepository.refreshBranch("design", "feature/rates"))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("index unavailable")));
        when(acl.getPath(project)).thenReturn("PricingProject");

        var exception = assertThrows(ConflictException.class, () -> service.delete(project, null));

        assertEquals("openl.error.409.project.delete.indexing.incomplete.message", exception.getErrorCode());
        verify(acl, never()).deleteAcl("design", "PricingProject");
        verify(workspaceManager).refreshWorkspaces();
    }

    /** A project edited in place is the folder of the design repository: closing it would close nothing. */
    @Test
    void update_project_status_refuses_to_close_a_project_edited_in_place() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), null,
                mock(ProjectStateValidator.class), mock(WebStudio.class));
        var project = mock(RulesProject.class);
        fillProject(project, repository(), "PricingProject", "PricingProject");
        when(project.getStatus()).thenReturn(ProjectStatus.EDITING);
        when(project.isInPlace()).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.READ))).thenReturn(true);

        var model = ProjectStatusUpdateModel.builder().status(ProjectStatus.CLOSED).build();
        var exception = assertThrows(ConflictException.class, () -> service.updateProjectStatus(project, model));

        assertEquals("openl.error.409.project.close.in-place.message", exception.getErrorCode());
        verify(project, never()).close();
    }

    @Test
    void update_project_status_rejects_closing_modified_project_without_force() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), null, projectStateValidator,
                mock(WebStudio.class));
        var project = mock(RulesProject.class);
        fillProject(project, repository(), "PricingProject", "PricingProject");
        when(project.getStatus()).thenReturn(ProjectStatus.EDITING);
        when(project.isModified()).thenReturn(true);
        when(projectStateValidator.canClose(project)).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.READ))).thenReturn(true);

        var model = ProjectStatusUpdateModel.builder().status(ProjectStatus.CLOSED).build();
        var exception = assertThrows(ConflictException.class, () -> service.updateProjectStatus(project, model));

        assertEquals("openl.error.409.project.close.modified.message", exception.getErrorCode());
        verify(project, never()).close();
    }

    /** A file uploaded while the request waits for another project of the session is not thrown away. */
    @Test
    void closing_and_switching_refuse_a_project_changed_while_they_waited() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var webStudio = mock(WebStudio.class);
        var projectModel = mock(ProjectModel.class);
        when(webStudio.getModel()).thenReturn(projectModel);
        var userWorkspace = mock(UserWorkspace.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), userWorkspace, projectStateValidator,
                webStudio);
        var project = mock(RulesProject.class);
        fillProject(project, repository(), "PricingProject", "PricingProject");
        when(project.getStatus()).thenReturn(ProjectStatus.VIEWING);
        when(project.isOpened()).thenReturn(true);
        when(project.isSupportsBranches()).thenReturn(true);
        when(project.getBranch()).thenReturn("main");
        when(projectStateValidator.canClose(project)).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.READ))).thenReturn(true);
        doAnswer(call -> {
            when(project.isModified()).thenReturn(true);
            call.<ProjectTurns.Action<Exception>>getArgument(1).run();
            return null;
        }).when(webStudio).inTurn(any(), any());

        for (var model : List.of(ProjectStatusUpdateModel.builder().status(ProjectStatus.CLOSED).build(),
                ProjectStatusUpdateModel.builder().branch("feature").build())) {
            when(project.isModified()).thenReturn(false);
            var exception = assertThrows(ConflictException.class, () -> service.updateProjectStatus(project, model));
            assertEquals("openl.error.409.project.close.modified.message", exception.getErrorCode());
        }

        verify(webStudio, times(2)).inTurn(any(), any());
        verify(projectModel, never()).clearModuleInfo();
        verify(project, never()).close();
        verify(userWorkspace, never()).setProjectBranch(any(), any());
    }

    @Test
    void update_project_status_preserves_current_branch_without_request_branch() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var userWorkspace = mock(UserWorkspace.class);
        var webStudio = mock(WebStudio.class);
        var projectModel = mock(ProjectModel.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), userWorkspace, projectStateValidator,
                webStudio);
        var project = mock(RulesProject.class);
        fillProject(project, repository(), "PricingProject", "PricingProject");
        when(project.getStatus()).thenReturn(ProjectStatus.VIEWING);
        when(project.isOpened()).thenReturn(true);
        when(project.isSupportsBranches()).thenReturn(true);
        when(project.getBranch()).thenReturn("release", "master");
        when(project.getLastHistoryVersion()).thenReturn("revision");
        when(projectStateValidator.canClose(project)).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.READ))).thenReturn(true);
        when(webStudio.getModel()).thenReturn(projectModel);

        try (var ignored = mockStatic(ProjectHistoryService.class)) {
            service.updateProjectStatus(project, ProjectStatusUpdateModel.builder()
                    .status(ProjectStatus.CLOSED)
                    .build());
        }

        verify(userWorkspace).setProjectBranch(project, "release");
        verify(project).close();
    }

    @Test
    void update_project_status_keeps_open_project_open_after_branch_switch() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var userWorkspace = mock(UserWorkspace.class);
        var webStudio = mock(WebStudio.class);
        var projectModel = mock(ProjectModel.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), userWorkspace,
                mock(ProjectStateValidator.class), webStudio);
        var project = mock(RulesProject.class);
        fillProject(project, repository(), "PricingProject", "PricingProject");
        when(project.isSupportsBranches()).thenReturn(true);
        when(project.getBranch()).thenReturn("main");
        when(project.isOpened()).thenReturn(true);
        when(project.getLastHistoryVersion()).thenReturn("revision");
        when(acl.isGranted(project, List.of(BasePermission.READ))).thenReturn(true);
        when(webStudio.getModel()).thenReturn(projectModel);
        when(userWorkspace.isOpenedOtherProject(project)).thenReturn(false);

        try (var ignored = mockStatic(ProjectHistoryService.class)) {
            service.updateProjectStatus(project, ProjectStatusUpdateModel.builder()
                    .branch("feature")
                    .build());
        }

        verify(project).releaseMyLock();
        verify(userWorkspace).setProjectBranch(project, "feature");
        verify(project).open();
    }

    @Test
    void switching_the_branch_moves_the_dependencies_its_branch_declares() throws Exception {
        var userWorkspace = mock(UserWorkspace.class);
        var service = serviceWithModel(userWorkspace);
        var resolver = resolverOf(service);
        var repository = repository();
        var project = branchProject(repository, "Consumer", "main");
        when(project.getBranch()).thenReturn("main", "feature");
        when(project.isOpened()).thenReturn(true);
        var provider = branchProject(repository, "Provider", "main");
        // Declared by Provider on the branch it moves to.
        var rates = branchProject(repository, "Rates", "main");
        var onBranch = branchProject(repository, "OnBranch", "feature");
        var edited = branchProject(repository, "Edited", "main");
        when(edited.isOpened()).thenReturn(true);
        when(edited.isModified()).thenReturn(true);
        // Declared only by the edited dependency, which keeps its branch.
        var editedOnly = branchProject(repository, "EditedOnly", "main");
        var otherRepository = mock(Repository.class);
        when(otherRepository.getId()).thenReturn("other");
        var foreign = branchProject(otherRepository, "Foreign", "main");
        // Reached only through another repository.
        var throughForeign = branchProject(repository, "ThroughForeign", "main");
        declares(resolver, project, provider, onBranch, edited, foreign);
        declares(resolver, provider, rates);
        declares(resolver, edited, editedOnly);
        declares(resolver, foreign, throughForeign);

        try (var ignored = mockStatic(ProjectHistoryService.class)) {
            service.updateProjectStatus(project, ProjectStatusUpdateModel.builder()
                    .branch("feature")
                    .switchDependencies(true)
                    .build());
        }

        verify(userWorkspace).setProjectBranch(project, "feature");
        verify(userWorkspace).setProjectBranch(provider, "feature");
        verify(userWorkspace).setProjectBranch(rates, "feature");
        for (var stays : List.of(onBranch, edited, editedOnly, foreign, throughForeign)) {
            verify(userWorkspace, never()).setProjectBranch(eq(stays), any());
        }
    }

    @Test
    void a_dependency_the_branch_cannot_take_keeps_its_branch_and_the_switch_goes_on() throws Exception {
        var userWorkspace = mock(UserWorkspace.class);
        var service = serviceWithModel(userWorkspace);
        var resolver = resolverOf(service);
        var repository = repository();
        var project = branchProject(repository, "Consumer", "main");
        when(project.getBranch()).thenReturn("main", "feature");
        when(project.isOpened()).thenReturn(true);
        var missing = branchProject(repository, "Missing", "main");
        doThrow(new ProjectException("Project ''{0}'' is not found in branch ''{1}''.", null, "Missing", "feature"))
                .when(userWorkspace).setProjectBranch(missing, "feature");
        var refused = branchProject(repository, "Refused", "main");
        when(refused.getLastHistoryVersion()).thenReturn(null);
        var provider = branchProject(repository, "Provider", "main");
        declares(resolver, project, missing, refused, provider);

        try (var ignored = mockStatic(ProjectHistoryService.class)) {
            service.updateProjectStatus(project, ProjectStatusUpdateModel.builder()
                    .branch("feature")
                    .switchDependencies(true)
                    .build());
        }

        verify(userWorkspace).setProjectBranch(provider, "feature");
        // The workspace has no history of the refused one on that branch, so it goes back where it was.
        verify(userWorkspace).setProjectBranch(refused, "main");
        verify(resolver, never()).getDependencies(missing);
        verify(resolver, never()).getDependencies(refused);
    }

    @Test
    void a_dependency_the_client_is_merging_keeps_its_branch() throws Exception {
        var userWorkspace = mock(UserWorkspace.class);
        var service = serviceWithModel(userWorkspace);
        var resolver = resolverOf(service);
        var repository = repository();
        var project = branchProject(repository, "Consumer", "main");
        when(project.getBranch()).thenReturn("main", "feature");
        when(project.isOpened()).thenReturn(true);
        var merging = branchProject(repository, "Merging", "main");
        var provider = branchProject(repository, "Provider", "main");
        declares(resolver, project, merging, provider);
        when(service.getMergeLauncher().isRunning(any())).thenAnswer(
                invocation -> invocation.<Supplier<RulesProject>>getArgument(0).get() == merging);

        try (var ignored = mockStatic(ProjectHistoryService.class)) {
            service.updateProjectStatus(project, ProjectStatusUpdateModel.builder()
                    .branch("feature")
                    .switchDependencies(true)
                    .build());
        }

        verify(userWorkspace, never()).setProjectBranch(eq(merging), any());
        verify(userWorkspace).setProjectBranch(provider, "feature");
    }

    @Test
    void a_dependency_whose_switch_fails_after_its_branch_changed_goes_back() throws Exception {
        var userWorkspace = mock(UserWorkspace.class);
        var service = serviceWithModel(userWorkspace);
        var resolver = resolverOf(service);
        var repository = repository();
        var project = branchProject(repository, "Consumer", "main");
        when(project.getBranch()).thenReturn("main", "feature");
        when(project.isOpened()).thenReturn(true);
        var rates = branchProject(repository, "Rates", "main");
        when(rates.isOpened()).thenReturn(true);
        var ratesBranch = new AtomicReference<>("main");
        when(rates.getBranch()).thenAnswer(invocation -> ratesBranch.get());
        doAnswer(invocation -> {
            ratesBranch.set(invocation.getArgument(1));
            return null;
        }).when(userWorkspace).setProjectBranch(eq(rates), any());
        declares(resolver, project, rates);

        try (var history = mockStatic(ProjectHistoryService.class)) {
            history.when(() -> ProjectHistoryService.deleteHistory(any(), eq("Rates")))
                    .thenThrow(new IOException("disk full"));
            service.updateProjectStatus(project, ProjectStatusUpdateModel.builder()
                    .branch("feature")
                    .switchDependencies(true)
                    .build());
        }

        var order = inOrder(userWorkspace);
        order.verify(userWorkspace).setProjectBranch(rates, "feature");
        order.verify(userWorkspace).setProjectBranch(rates, "main");
        assertEquals("main", rates.getBranch());
    }

    @Test
    void a_dependency_that_cannot_go_back_is_opened_on_the_branch_it_is_on() throws Exception {
        var userWorkspace = mock(UserWorkspace.class);
        var service = serviceWithModel(userWorkspace);
        var resolver = resolverOf(service);
        var repository = repository();
        var project = branchProject(repository, "Consumer", "main");
        when(project.getBranch()).thenReturn("main", "feature");
        when(project.isOpened()).thenReturn(true);
        var rates = branchProject(repository, "Rates", "main");
        when(rates.isOpened()).thenReturn(true);
        var ratesBranch = new AtomicReference<>("main");
        when(rates.getBranch()).thenAnswer(invocation -> ratesBranch.get());
        doAnswer(invocation -> {
            ratesBranch.set(invocation.getArgument(1));
            return null;
        }).when(userWorkspace).setProjectBranch(rates, "feature");
        // The branch it came from is gone from the index meanwhile.
        doThrow(new ProjectException("Project ''{0}'' is not found in branch ''{1}''.", null, "Rates", "main"))
                .when(userWorkspace).setProjectBranch(rates, "main");
        declares(resolver, project, rates);

        try (var history = mockStatic(ProjectHistoryService.class)) {
            history.when(() -> ProjectHistoryService.deleteHistory(any(), eq("Rates")))
                    .thenThrow(new IOException("disk full"));
            service.updateProjectStatus(project, ProjectStatusUpdateModel.builder()
                    .branch("feature")
                    .switchDependencies(true)
                    .build());
        }

        assertEquals("feature", rates.getBranch());
        // Its copy follows the branch it is on now.
        verify(rates).open();
    }

    @Test
    void a_dependency_that_can_neither_go_back_nor_open_is_closed() throws Exception {
        var userWorkspace = mock(UserWorkspace.class);
        var service = serviceWithModel(userWorkspace);
        var resolver = resolverOf(service);
        var repository = repository();
        var project = branchProject(repository, "Consumer", "main");
        when(project.getBranch()).thenReturn("main", "feature");
        when(project.isOpened()).thenReturn(true);
        var rates = branchProject(repository, "Rates", "main");
        when(rates.isOpened()).thenReturn(true);
        var ratesBranch = new AtomicReference<>("main");
        when(rates.getBranch()).thenAnswer(invocation -> ratesBranch.get());
        doAnswer(invocation -> {
            ratesBranch.set(invocation.getArgument(1));
            return null;
        }).when(userWorkspace).setProjectBranch(rates, "feature");
        doThrow(new ProjectException("Project ''{0}'' is not found in branch ''{1}''.", null, "Rates", "main"))
                .when(userWorkspace).setProjectBranch(rates, "main");
        var openFailure = new ProjectException("Cannot open the project.");
        doThrow(openFailure).when(rates).open();
        declares(resolver, project, rates);
        var model = ProjectStatusUpdateModel.builder().branch("feature").switchDependencies(true).build();

        try (var history = mockStatic(ProjectHistoryService.class)) {
            history.when(() -> ProjectHistoryService.deleteHistory(any(), eq("Rates")))
                    .thenThrow(new IOException("disk full"));
            var error = assertThrows(ProjectException.class, () -> service.updateProjectStatus(project, model));
            assertSame(openFailure, error);
        }

        // Closed rather than shown with the copy of the branch it left.
        verify(rates).close();
    }

    @Test
    void switching_the_branch_leaves_the_dependencies_where_they_are_unless_asked() throws Exception {
        var userWorkspace = mock(UserWorkspace.class);
        var service = serviceWithModel(userWorkspace);
        var resolver = resolverOf(service);
        var project = branchProject(repository(), "Consumer", "main");
        when(project.isOpened()).thenReturn(true);

        try (var ignored = mockStatic(ProjectHistoryService.class)) {
            service.updateProjectStatus(project, ProjectStatusUpdateModel.builder().branch("feature").build());
        }

        verify(userWorkspace).setProjectBranch(project, "feature");
        verify(resolver, never()).getDependencies(any());
    }

    @Test
    void switching_the_branch_of_a_closed_project_leaves_its_dependencies_where_they_are() throws Exception {
        var userWorkspace = mock(UserWorkspace.class);
        var service = serviceWithModel(userWorkspace);
        var resolver = resolverOf(service);
        var project = branchProject(repository(), "Consumer", "main");

        service.updateProjectStatus(project, ProjectStatusUpdateModel.builder()
                .branch("feature")
                .switchDependencies(true)
                .build());

        verify(userWorkspace).setProjectBranch(project, "feature");
        verify(resolver, never()).getDependencies(any());
    }

    @Test
    void opening_with_the_dependencies_moves_them_and_opens_each_once() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var userWorkspace = mock(UserWorkspace.class);
        var webStudio = mock(WebStudio.class);
        var projectModel = mock(ProjectModel.class);
        when(webStudio.getModel()).thenReturn(projectModel);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), userWorkspace, projectStateValidator,
                webStudio);
        var resolver = resolverOf(service);
        var repository = repository();
        var project = branchProject(repository, "Consumer", "feature");
        when(acl.isGranted(project, List.of(BasePermission.READ))).thenReturn(true);
        when(projectStateValidator.canOpen(project)).thenReturn(true);
        var closed = branchProject(repository, "Provider", "main");
        var opened = branchProject(repository, "Rates", "main");
        when(opened.isOpened()).thenReturn(true);
        var edited = branchProject(repository, "Draft", "main");
        when(edited.isOpened()).thenReturn(true);
        when(edited.isModified()).thenReturn(true);
        // On the branch already, but the client is merging it.
        var merging = branchProject(repository, "Merging", "feature");
        when(service.getMergeLauncher().isRunning(any())).thenAnswer(
                invocation -> invocation.<Supplier<RulesProject>>getArgument(0).get() == merging);
        declares(resolver, project, closed, opened, edited, merging);
        when(resolver.getProjectDependencies(project)).thenReturn(List.of(closed, opened, edited, merging));

        try (var ignored = mockStatic(ProjectHistoryService.class)) {
            service.updateProjectStatus(project, ProjectStatusUpdateModel.builder()
                    .status(ProjectStatus.VIEWING)
                    .openDependencies(true)
                    .switchDependencies(true)
                    .build());
        }

        var order = inOrder(project, userWorkspace, closed);
        order.verify(project).open();
        order.verify(userWorkspace).setProjectBranch(closed, "feature");
        order.verify(closed).open();
        // The move reopened it on the branch already.
        verify(opened, times(1)).open();
        // Opening it again would overwrite its unsaved changes.
        verify(edited, never()).open();
        verify(userWorkspace, never()).setProjectBranch(eq(edited), any());
        // It stays read-only while its merge runs.
        verify(merging, never()).open();
    }

    @Test
    void an_open_project_opens_its_dependencies_on_its_branch() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var userWorkspace = mock(UserWorkspace.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), userWorkspace);
        var resolver = resolverOf(service);
        var repository = repository();
        var project = branchProject(repository, "Consumer", "feature");
        when(project.isOpened()).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.READ))).thenReturn(true);
        var provider = branchProject(repository, "Provider", "main");
        declares(resolver, project, provider);
        when(resolver.getProjectDependencies(project)).thenReturn(List.of(provider));

        service.updateProjectStatus(project, ProjectStatusUpdateModel.builder()
                .status(ProjectStatus.VIEWING)
                .openDependencies(true)
                .switchDependencies(true)
                .build());

        verify(project, never()).open();
        verify(userWorkspace).setProjectBranch(provider, "feature");
        verify(provider).open();
    }

    /** A closed project of a repository with branches, on the given branch, with a saved revision there. */
    private RulesProject branchProject(Repository repository, String name, String branch) {
        var project = project(repository, name, name);
        when(project.isSupportsBranches()).thenReturn(true);
        when(project.getBranch()).thenReturn(branch);
        when(project.getLastHistoryVersion()).thenReturn("revision");
        return project;
    }

    /** Has the project declare the given projects itself in its {@code rules.xml}. */
    private static void declares(ProjectDependencyResolver resolver, RulesProject project, RulesProject... declared) {
        var dependencies = new ArrayList<ProjectDependency>();
        for (var dependency : declared) {
            dependencies.add(new ProjectDependency(dependency.toString(), dependency, false, null));
        }
        when(resolver.getDependencies(project)).thenReturn(dependencies);
    }

    /** A service whose editor model can be cleared, as switching an open project needs. */
    private static WorkspaceProjectService serviceWithModel(UserWorkspace userWorkspace) {
        var webStudio = mock(WebStudio.class);
        var projectModel = mock(ProjectModel.class);
        when(webStudio.getModel()).thenReturn(projectModel);
        return newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class), userWorkspace,
                mock(ProjectStateValidator.class), webStudio);
    }

    private static ProjectDependencyResolver resolverOf(WorkspaceProjectService service) {
        return (ProjectDependencyResolver) ReflectionTestUtils.getField(service, "projectDependencyResolver");
    }

    @Test
    void update_project_status_rejects_opening_revision_for_modified_project_without_force() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var userWorkspace = mock(UserWorkspace.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), userWorkspace, projectStateValidator,
                mock(WebStudio.class));
        var project = mock(RulesProject.class);
        fillProject(project, repository(), "PricingProject", "PricingProject");
        when(project.isOpened()).thenReturn(true);
        when(project.isModified()).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.READ))).thenReturn(true);
        when(userWorkspace.isOpenedOtherProject(any())).thenReturn(false);

        var model = ProjectStatusUpdateModel.builder()
                .status(ProjectStatus.VIEWING)
                .revision("rev-1")
                .build();
        var exception = assertThrows(ConflictException.class, () -> service.updateProjectStatus(project, model));

        assertEquals("openl.error.409.project.close.modified.message", exception.getErrorCode());
        verify(projectStateValidator, never()).canOpen(project);
        verify(project, never()).openVersion(any());
    }

    @Test
    void update_project_status_forces_opening_revision_for_modified_project() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var projectStateValidator = mock(ProjectStateValidator.class);
        var userWorkspace = mock(UserWorkspace.class);
        var webStudio = mock(WebStudio.class);
        var projectModel = mock(ProjectModel.class);
        when(webStudio.getModel()).thenReturn(projectModel);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), userWorkspace, projectStateValidator,
                webStudio);
        var project = mock(RulesProject.class);
        fillProject(project, repository(), "PricingProject", "PricingProject");
        when(project.isOpened()).thenReturn(true);
        when(project.isModified()).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.READ))).thenReturn(true);
        when(userWorkspace.isOpenedOtherProject(any())).thenReturn(false);

        service.updateProjectStatus(project, ProjectStatusUpdateModel.builder()
                .status(ProjectStatus.VIEWING)
                .revision("rev-1")
                .discardChanges(true)
                .build());

        verify(projectStateValidator, never()).canOpen(project);
        verify(project).releaseMyLock();
        verify(project).openVersion("rev-1");
    }

    @Test
    void update_project_status_rejects_a_revision_the_design_repository_does_not_have() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var userWorkspace = mock(UserWorkspace.class);
        var webStudio = mock(WebStudio.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), userWorkspace,
                mock(ProjectStateValidator.class), webStudio);
        var repository = repository();
        var head = new FileData();
        head.setName("PricingProject");
        head.setVersion("rev-9");
        when(repository.check("PricingProject")).thenReturn(head);
        var project = mock(RulesProject.class);
        fillProject(project, repository, "PricingProject", "PricingProject");
        when(project.isOpened()).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.READ))).thenReturn(true);

        var model = ProjectStatusUpdateModel.builder()
                .status(ProjectStatus.VIEWING)
                .revision("DEFAULT")
                .discardChanges(true)
                .build();
        var exception = assertThrows(NotFoundException.class, () -> service.updateProjectStatus(project, model));

        assertEquals("openl.error.404.project.revision.message", exception.getErrorCode());
        assertArrayEquals(new Object[]{"DEFAULT"}, exception.getArgs());
        verify(webStudio, never()).getModel();
        verify(project, never()).releaseMyLock();
        verify(project, never()).openVersion(any());
    }

    @Test
    void update_project_status_rejects_switching_branch_for_modified_project_without_force() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var userWorkspace = mock(UserWorkspace.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), userWorkspace);
        var project = mock(RulesProject.class);
        fillProject(project, repository(), "PricingProject", "PricingProject");
        when(project.isSupportsBranches()).thenReturn(true);
        when(project.getBranch()).thenReturn("main");
        when(project.isOpened()).thenReturn(true);
        when(project.isModified()).thenReturn(true);

        var model = ProjectStatusUpdateModel.builder().branch("feature").build();
        var exception = assertThrows(ConflictException.class, () -> service.updateProjectStatus(project, model));

        assertEquals("openl.error.409.project.close.modified.message", exception.getErrorCode());
        verify(userWorkspace, never()).setProjectBranch(any(), any());
    }

    @Test
    void a_request_that_names_no_module_is_answered_about_the_one_the_reader_has_open() {
        var webStudio = mock(WebStudio.class);
        var moduleModel = mock(ProjectModel.class);
        var service = spy(newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class)));
        var registry = mock(CompilationJobRegistry.class);
        doReturn(registry).when(service).getCompilationJobRegistry();
        var project = openedProject(webStudio, moduleModel, "Pricing", "Main", "Claims");
        var descriptor = webStudio.getProjectByName("design", "Pricing");
        var open = descriptor.getModules().get(1);
        open.setProject(descriptor);
        when(webStudio.getCurrentModule()).thenReturn(open);

        service.openProject(project, null);

        // Not the project's first module: opening that one would compile it in place of the module being
        // read, and the answer would then wait for a compilation it started itself.
        verify(webStudio).init("design", "main", "Pricing", "Claims");
    }

    @Test
    void create_new_table_creates_a_module_when_module_path_is_supplied() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var tableCreatorService = mock(TableCreatorService.class);
        var descriptor = new ProjectDescriptor();
        descriptor.setName("PricingProject");
        var project = project(repository(), "PricingProject", "PricingProject");
        when(project.isOpened()).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        when(webStudio.getProjectByName("design", "PricingProject")).thenReturn(descriptor);
        when(webStudio.getCurrentProject()).thenReturn(project);
        var service = newService(
                acl,
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                tableCreatorService);
        var table = rawTable("NewTable");
        var request = new CreateNewTableRequest(
                "NewModule",
                "Rules",
                "rules/NewModule.xlsx",
                table, null);

        service.createNewTable(project, request);

        verify(tableCreatorService).requireTableName("NewTable");
        verify(tableCreatorService).createModuleWithTable(project, descriptor, request, table);
    }

    @Test
    void create_new_table_names_a_module_the_project_does_not_declare() {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var tableCreatorService = mock(TableCreatorService.class);
        var service = newService(
                acl,
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                tableCreatorService);
        var project = openedProject(webStudio, mock(ProjectModel.class), "Pricing", "Claims");
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var request = new CreateNewTableRequest("Rules", null, null, rawTable("Factor"), null);

        var error = assertThrows(NotFoundException.class, () -> service.createNewTable(project, request));

        // The module is named, and so is the way to a new one: the project itself is found.
        assertEquals("openl.error.404.table.module.not-found.message", error.getErrorCode());
        assertArrayEquals(new Object[]{"Rules"}, error.getArgs());
        verify(webStudio, never()).init(any(), any(), any(), any());
        verifyNoInteractions(tableCreatorService);
    }

    @Test
    void opening_an_unknown_module_is_not_found_as_a_module() {
        var webStudio = mock(WebStudio.class);
        var service = newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                mock(TableCreatorService.class));
        var project = openedProject(webStudio, mock(ProjectModel.class), "Pricing", "Claims");

        var error = assertThrows(NotFoundException.class, () -> service.openProject(project, "Absent"));

        assertEquals("openl.error.404.project.module.identifier.message", error.getErrorCode());
    }

    @Test
    void create_new_table_locks_the_target_project_when_the_session_has_none_open() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var tableCreatorService = mock(TableCreatorService.class);
        var descriptor = new ProjectDescriptor();
        descriptor.setName("PricingProject");
        var project = project(repository(), "PricingProject", "PricingProject");
        when(project.isOpened()).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        when(webStudio.getProjectByName("design", "PricingProject")).thenReturn(descriptor);
        // A project with no modules never opens, so the session keeps no current project.
        when(webStudio.getCurrentProject()).thenReturn(null);
        var service = newService(
                acl,
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                tableCreatorService);
        var table = rawTable("NewTable");
        var request = new CreateNewTableRequest(
                "NewModule",
                "Rules",
                "rules/NewModule.xlsx",
                table, null);

        service.createNewTable(project, request);

        verify(tableCreatorService).createModuleWithTable(project, descriptor, request, table);
    }

    @Test
    void create_new_table_rejects_a_non_raw_new_module_request_as_bad_request() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var project = project(repository(), "PricingProject", "PricingProject");
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var tableCreatorService = mock(TableCreatorService.class);
        var service = newService(
                acl,
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                mock(WebStudio.class),
                mock(AclProjectsHelper.class),
                tableCreatorService);
        var request = new CreateNewTableRequest(
                "NewModule",
                "Rules",
                "rules/NewModule.xlsx",
                mock(EditableTableView.class), null);

        var exception = assertThrows(BadRequestException.class, () -> service.createNewTable(project, request));

        assertEquals("openl.error.400.table.new-module.raw-source.message", exception.getErrorCode());
        verify(tableCreatorService, never()).createModuleWithTable(any(), any(), any(), any());
    }

    @Test
    void tables_of_a_project_without_modules_are_none_rather_than_not_found() {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var descriptor = new ProjectDescriptor();
        descriptor.setName("PricingProject");
        var project = project(repository(), "PricingProject", "PricingProject");
        when(project.isOpened()).thenReturn(true);
        when(webStudio.getProjectByName("design", "PricingProject")).thenReturn(descriptor);
        var service = newService(
                acl,
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                mock(TableCreatorService.class));

        // Such a project is where the table creator gets its first module from, so it has to be able to ask.
        var tables = service.getTables(project, ProjectTableCriteriaQuery.builder().build(), Pageable.unpaged());

        assertTrue(tables.getContent().isEmpty());
        assertEquals(0L, tables.getTotal());
    }

    @Test
    void created_table_is_read_by_the_identifier_returned_by_the_writer() {
        var summaryTableReader = mock(SummaryTableReader.class);
        var service = spy(newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                mock(WebStudio.class),
                mock(AclProjectsHelper.class),
                mock(TableCreatorService.class),
                summaryTableReader));
        var project = mock(RulesProject.class);
        var projectModel = mock(ProjectModel.class);
        var handle = mock(ProjectHandle.class);
        var openLTable = mock(IOpenLTable.class);
        var expected = SummaryTableView.builder()
                .id("created-id")
                .tableType("RawSource")
                .kind(TableKind.CONSTANTS)
                .name("Constants")
                .build();
        when(handle.awaitCompiled()).thenReturn(projectModel);
        when(projectModel.getTableById("created-id")).thenReturn(openLTable);
        when(summaryTableReader.read(openLTable)).thenReturn(expected);
        doReturn(handle).when(service).openProject(project, "Main");

        var created = service.getCreatedTable(project, "Main", "created-id", "Constants");

        assertEquals(expected, created);
        verify(projectModel).getTableById("created-id");
        verify(summaryTableReader).read(openLTable);
    }

    @Test
    void create_new_table_rejects_a_case_insensitive_duplicate_module_name() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var tableCreatorService = mock(TableCreatorService.class);
        var descriptor = new ProjectDescriptor();
        descriptor.setName("PricingProject");
        var module = new Module();
        module.setName("Pricing");
        module.setRulesRootPath("rules/Pricing.xlsx");
        descriptor.setModules(List.of(module));
        var project = project(repository(), "PricingProject", "PricingProject");
        when(project.isOpened()).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        when(webStudio.getProjectByName("design", "PricingProject")).thenReturn(descriptor);
        var service = newService(
                acl,
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                tableCreatorService);
        var request = new CreateNewTableRequest(
                "pricing",
                "Rules",
                "rules/Replacement.xlsx",
                rawTable("Replacement"), null);


        var exception = assertThrows(ConflictException.class, () -> service.createNewTable(project, request));

        assertEquals("openl.error.409.table.new-module.exists.message", exception.getErrorCode());
        // A duplicate name is ordinary input: nothing is written, and the lock the request took is given
        // back by the interceptor — see ProjectLockInterceptorTest.
        verify(tableCreatorService, never()).createModuleWithTable(any(), any(), any(), any());
    }

    @Test
    void create_new_table_releases_the_lock_when_the_table_layout_is_refused() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var tableCreatorService = mock(TableCreatorService.class);
        var project = project(repository(), "PricingProject", "PricingProject");
        when(project.isOpened()).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        when(webStudio.getProjectByName("design", "PricingProject")).thenReturn(emptyModulesDescriptor());
        var service = newService(
                acl,
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                tableCreatorService);
        var request = new CreateNewTableRequest(
                "pricing",
                "Rules",
                "rules/Pricing.xlsx",
                rawTable("Pricing"), null);
        // What a matrix carrying a blank line is answered with once it reaches the sheet.
        doThrow(new BadRequestException("table.action.line.all-empty.message"))
                .when(tableCreatorService).createModuleWithTable(any(), any(), any(), any());

        assertThrows(BadRequestException.class, () -> service.createNewTable(project, request));

        // A refused layout is ordinary input too, and leaves nothing written behind.
    }

    @Test
    void copy_table_into_a_new_module_of_markdown_files_writes_the_copy_as_its_first_file() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var tableCreatorService = mock(TableCreatorService.class);
        var tableCopyService = mock(TableCopyService.class);
        var service = spy(newCopyService(acl, webStudio, tableCreatorService, tableCopyService,
                mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = project(repository(), "PricingProject", "PricingProject");
        var descriptor = emptyModulesDescriptor();
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        when(project.isOpened()).thenReturn(true);
        when(webStudio.getProjectByName("design", "PricingProject")).thenReturn(descriptor);
        var source = mock(IOpenLTable.class);
        when(source.getType()).thenReturn(XlsNodeTypes.XLS_DT.toString());
        stubResolvedSource(service, project, source);
        var grid = mock(MarkdownGrid.class);
        when(tableCreatorService.newMarkdownModule(project, descriptor, "Rates", "rules/Rates", "rates", "CopyName",
                TableKind.RULES)).thenReturn(grid);
        var request = new CopyTableRequest("Rates", "rates", "rules/Rates", "CopyName", null);

        var copyId = service.copyTable(project, "src-id", request).id();

        // The module is made by the file of the copy, so there is no module to compile before the copy is written
        assertNull(copyId);
        verify(tableCopyService).copyInto(eq(source), eq("CopyName"), isNull(), eq(grid), any(), isNull());
        verify(tableCreatorService, never()).createEmptyModule(any(), any(), any(), any(), any());
        verify(service, never()).openProject(project, "Rates");
    }

    @Test
    void copy_table_into_a_new_module_writes_the_copy_and_returns_no_identifier() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var tableCreatorService = mock(TableCreatorService.class);
        var tableCopyService = mock(TableCopyService.class);
        var service = spy(newCopyService(acl, webStudio, tableCreatorService, tableCopyService,
                mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = project(repository(), "PricingProject", "PricingProject");
        var descriptor = emptyModulesDescriptor();
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        when(project.isOpened()).thenReturn(true);
        when(webStudio.getProjectByName("design", "PricingProject")).thenReturn(descriptor);
        var source = mock(IOpenLTable.class);
        stubResolvedSource(service, project, source);
        var destModel = mock(ProjectModel.class);
        var destHandle = mock(ProjectHandle.class);
        when(destHandle.awaitCompiled()).thenReturn(destModel);
        doReturn(destHandle).when(service).openProject(project, "NewModule");
        var destGrid = mock(XlsSheetGridModel.class);
        when(tableCreatorService.sheetGridModel(destModel, "CopyName")).thenReturn(destGrid);
        var request = new CopyTableRequest("NewModule", null, "rules/NewModule.xlsx", "CopyName", null);

        var copyId = service.copyTable(project, "src-id", request).id();

        // A new module has no compiled identifier yet, so the copy is resolved by name afterwards.
        assertNull(copyId);
        // The sheet defaults to the copy's name, and the copy is written into the freshly created module.
        verify(tableCreatorService).createEmptyModule(project, descriptor, "NewModule", "rules/NewModule.xlsx",
                "CopyName");
        verify(tableCopyService).copyInto(eq(source), eq("CopyName"), isNull(), eq(destGrid), any(), any());
        verify(tableCreatorService, never()).deleteModule(any(), any(), any());
    }

    @Test
    void copy_table_rejects_a_case_insensitive_duplicate_module_name() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var tableCreatorService = mock(TableCreatorService.class);
        var service = spy(newCopyService(acl, webStudio, tableCreatorService, mock(TableCopyService.class),
                mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = project(repository(), "PricingProject", "PricingProject");
        var descriptor = new ProjectDescriptor();
        descriptor.setName("PricingProject");
        var existing = new Module();
        existing.setName("newmodule");
        existing.setRulesRootPath("rules/newmodule.xlsx");
        descriptor.setModules(new ArrayList<>(List.of(existing)));
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        when(project.isOpened()).thenReturn(true);
        when(webStudio.getProjectByName("design", "PricingProject")).thenReturn(descriptor);
        stubResolvedSource(service, project, mock(IOpenLTable.class));
        // A different path, so only the case-insensitive name collision rejects the request.
        var request = new CopyTableRequest("NewModule", null, "rules/Other.xlsx", "CopyName", null);

        var exception = assertThrows(ConflictException.class, () -> service.copyTable(project, "src-id", request));

        assertEquals("openl.error.409.table.new-module.exists.message", exception.getErrorCode());
        // A duplicate name is ordinary input; nothing of the module is created.
        verify(tableCreatorService, never()).createEmptyModule(any(), any(), any(), any(), any());
    }

    @Test
    void copy_table_rolls_back_the_created_module_and_releases_the_lock_when_the_write_fails() {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var tableCreatorService = mock(TableCreatorService.class);
        var tableCopyService = mock(TableCopyService.class);
        var service = spy(newCopyService(acl, webStudio, tableCreatorService, tableCopyService,
                mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = project(repository(), "PricingProject", "PricingProject");
        var descriptor = emptyModulesDescriptor();
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        when(project.isOpened()).thenReturn(true);
        when(webStudio.getProjectByName("design", "PricingProject")).thenReturn(descriptor);
        var source = mock(IOpenLTable.class);
        stubResolvedSource(service, project, source);
        var destModel = mock(ProjectModel.class);
        var destHandle = mock(ProjectHandle.class);
        when(destHandle.awaitCompiled()).thenReturn(destModel);
        doReturn(destHandle).when(service).openProject(project, "NewModule");
        var destGrid = mock(XlsSheetGridModel.class);
        when(tableCreatorService.sheetGridModel(destModel, "CopyName")).thenReturn(destGrid);
        when(tableCopyService.copyInto(any(), any(), any(), any(), any(), any()))
                .thenThrow(new RuntimeException("boom"));
        when(project.isLockedByMe()).thenReturn(false, true);
        var request = new CopyTableRequest("NewModule", null, "rules/NewModule.xlsx", "CopyName", null);

        var exception = assertThrows(RuntimeException.class, () -> service.copyTable(project, "src-id", request));

        assertEquals("boom", exception.getMessage());
        // The empty module was registered before the write failed, so it is removed to leave no phantom behind.
        // The lock the request took goes back with the refusal — see ProjectLockInterceptorTest.
        verify(tableCreatorService).deleteModule(project, "NewModule", "rules/NewModule.xlsx");
    }

    /**
     * A table no reader takes is read as a grid: the shape of its kind names other cells than the table holds, so a
     * write in that shape would put the values into the wrong cells.
     */
    @Test
    void a_table_read_as_a_grid_is_not_written_in_the_shape_of_its_kind() {
        var table = mock(IOpenLTable.class);
        var other = mock(IOpenLTable.class);
        EditableTableReader<?, ?> reader = mock(EditableTableReader.class);
        when(reader.supports(other)).thenReturn(true);
        var readers = List.of(reader);

        var refused = assertThrows(BadRequestException.class,
                () -> WorkspaceProjectService.requireShapedRead(table, "SmartLookup", readers));

        assertEquals("openl.error.400.table.view.not-supported.message", refused.getErrorCode());
        assertArrayEquals(new Object[]{"SmartLookup", "RawSource"}, refused.getArgs());
        assertDoesNotThrow(() -> WorkspaceProjectService.requireShapedRead(table, RawTableView.TABLE_TYPE, readers));
        assertDoesNotThrow(() -> WorkspaceProjectService.requireShapedRead(other, "SmartLookup", readers));
    }

    @Test
    void a_refused_write_has_the_module_built_from_its_workbook_again() {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var tablePropertiesService = mock(TablePropertiesService.class);
        var service = spy(newCopyService(acl, webStudio, mock(TableCreatorService.class),
                mock(TableCopyService.class), mock(SummaryTableReader.class), tablePropertiesService));
        var project = project(repository(), "PricingProject", "PricingProject");
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var currentProject = mock(RulesProject.class);
        when(webStudio.getCurrentProject()).thenReturn(currentProject);
        var module = new Module();
        module.setName("Pricing");
        when(webStudio.getCurrentModule()).thenReturn(module);
        doNothing().when(service).compileModule(currentProject, "Pricing", false);
        stubResolvedSource(service, project, mock(IOpenLTable.class));
        var properties = List.of(new TableProperty("state", "AL"));
        when(tablePropertiesService.write(any(), eq(properties)))
                .thenThrow(new BadRequestException("table.action.line.all-empty.message"));

        assertThrows(BadRequestException.class,
                () -> service.updateTableProperties(project, "src-id", properties, null, null));

        // The refused write stopped part-way, leaving what it had changed in the workbook the session holds.
        // Every request after it would read that, so the module is built from the disk again — now, whatever
        // the automatic-compilation setting says — and compiled at once: until then the screens would be told
        // nothing about it, a change another program makes included.
        verify(webStudio).rebuildCurrentModule();
        verify(service).compileModule(currentProject, "Pricing", false);
    }

    /** A write based on a table read before another change of it would overwrite that change. */
    @Test
    void a_write_based_on_another_version_of_the_table_is_refused_before_anything_is_written() {
        var tablePropertiesService = mock(TablePropertiesService.class);
        var project = project(repository(), "PricingProject", "PricingProject");
        var service = versionedTableService(tablePropertiesService, project);
        var properties = List.of(new TableProperty("state", "AL"));

        var refused = assertThrows(PreconditionFailedException.class,
                () -> service.updateTableProperties(project, "src-id", properties, null, "read-before"));

        assertEquals("openl.error.412.table.changed.since.read.message", refused.getErrorCode());
        verify(tablePropertiesService, never()).write(any(), any());
        // Nothing was written, so the module the session holds stands as it is
        verify(service, never()).compileModule(any(), any(), anyBoolean());
    }

    @Test
    void a_write_based_on_the_current_version_of_the_table_is_written() {
        var tablePropertiesService = mock(TablePropertiesService.class);
        var project = project(repository(), "PricingProject", "PricingProject");
        var service = versionedTableService(tablePropertiesService, project);
        var properties = List.of(new TableProperty("state", "AL"));
        when(tablePropertiesService.write(any(), eq(properties))).thenReturn("src-id");

        assertEquals("src-id", service.updateTableProperties(project, "src-id", properties, null, "current").id());
        assertEquals("src-id", service.updateTableProperties(project, "src-id", properties, null, null).id(),
                "a write that names no version is not compared");
    }

    /**
     * A write takes the version the table had away, even while the module is not compiled again: a second write
     * based on the same read would overwrite the first one.
     */
    @Test
    void a_second_write_based_on_the_version_the_first_write_was_based_on_is_refused() {
        var tablePropertiesService = mock(TablePropertiesService.class);
        var project = project(repository(), "PricingProject", "PricingProject");
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var service = spy(newCopyService(acl, webStudio, mock(TableCreatorService.class),
                mock(TableCopyService.class), mock(SummaryTableReader.class), tablePropertiesService));
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var currentProject = mock(RulesProject.class);
        when(webStudio.getCurrentProject()).thenReturn(currentProject);
        var version = new AtomicReference<>("read");
        var table = mock(IOpenLTable.class);
        when(table.getVersion()).thenAnswer(invocation -> version.get());
        doAnswer(invocation -> {
            version.set("written");
            return null;
        }).when(table).markWritten();
        stubResolvedSource(service, project, table);
        var properties = List.of(new TableProperty("state", "AL"));
        when(tablePropertiesService.write(any(), eq(properties))).thenReturn("src-id");

        service.updateTableProperties(project, "src-id", properties, null, "read");

        assertThrows(PreconditionFailedException.class,
                () -> service.updateTableProperties(project, "src-id", properties, null, "read"));
        verify(tablePropertiesService, times(1)).write(any(), any());
        assertEquals("src-id", service.updateTableProperties(project, "src-id", properties, null, "written").id());
    }

    /** A service whose table {@code src-id} of the project has the version {@code current}. */
    private WorkspaceProjectService versionedTableService(TablePropertiesService tablePropertiesService,
                                                          RulesProject project) {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var service = spy(newCopyService(acl, webStudio, mock(TableCreatorService.class),
                mock(TableCopyService.class), mock(SummaryTableReader.class), tablePropertiesService));
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var currentProject = mock(RulesProject.class);
        when(webStudio.getCurrentProject()).thenReturn(currentProject);
        var table = mock(IOpenLTable.class);
        when(table.getVersion()).thenReturn("current");
        stubResolvedSource(service, project, table);
        return service;
    }

    @Test
    void a_write_that_renames_a_table_leaves_its_old_id_naming_it() {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var tablePropertiesService = mock(TablePropertiesService.class);
        var service = spy(newCopyService(acl, webStudio, mock(TableCreatorService.class),
                mock(TableCopyService.class), mock(SummaryTableReader.class), tablePropertiesService));
        var project = project(repository(), "PricingProject", "PricingProject");
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var currentProject = mock(RulesProject.class);
        when(webStudio.getCurrentProject()).thenReturn(currentProject);
        var model = stubResolvedSource(service, project, mock(IOpenLTable.class));
        var folder = tempDir.resolve("renamed");
        var descriptor = new ProjectDescriptor();
        descriptor.setProjectFolder(folder);
        when(model.getModuleInfo().getProject()).thenReturn(descriptor);
        var properties = List.of(new TableProperty("id", "greet"));
        when(tablePropertiesService.write(any(), eq(properties))).thenReturn("new-id");

        var edited = service.updateTableProperties(project, "src-id", properties, null, null);
        assertEquals(new WorkspaceProjectService.EditedTable("new-id", true), edited);
        assertEquals("new-id", StaleTableIds.currentIdOf(folder, "src-id"));
    }

    @Test
    void a_moved_workbook_leaves_the_old_ids_of_its_tables_naming_them() throws Exception {
        var webStudio = mock(WebStudio.class);
        var service = spy(newCopyService(mock(RepositoryAclService.class), webStudio, mock(TableCreatorService.class),
                mock(TableCopyService.class), mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var folder = tempDir.resolve("moved");
        var model = TableTestProjects.projectModel(folder, "Main", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "Datatype Greeting");
            TableTestProjects.row(sheet, 2, 1, "String", "text");
        });
        var id = TableTestProjects.table(model, "Greeting").getId();
        var project = project(repository(), "PricingProject", "PricingProject");
        when(project.isOpened()).thenReturn(true);
        doReturn(model.getModuleInfo().getProject()).when(service).getProjectDescriptor(project);
        when(webStudio.getModel()).thenReturn(model);

        var renames = service.tableRenamesOfMove(project, "Main.xlsx", "Moved.xlsx");
        Files.move(folder.resolve("Main.xlsx"), folder.resolve("Moved.xlsx"));
        renames.run();

        var moved = TableTestProjects.table(TableTestProjects.projectModel(folder), "Greeting").getId();
        assertNotEquals(id, moved);
        assertEquals(moved, StaleTableIds.currentIdOf(folder, id));
        when(webStudio.getModel()).thenReturn(null);
        service.tableRenamesOfMove(project, "Moved.xlsx", "Main.xlsx").run();
        assertEquals(moved, StaleTableIds.currentIdOf(folder, id), "a session with no project open learns nothing");
    }

    // The pause stands for a long write, so an overlapping second write would be caught in it.
    @SuppressWarnings("java:S2925")
    @Test
    void two_writes_of_one_session_never_reach_the_workbook_at_the_same_time() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var tablePropertiesService = mock(TablePropertiesService.class);
        var service = spy(newCopyService(acl, webStudio, mock(TableCreatorService.class),
                mock(TableCopyService.class), mock(SummaryTableReader.class), tablePropertiesService));
        var project = project(repository(), "PricingProject", "PricingProject");
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var currentProject = mock(RulesProject.class);
        when(webStudio.getCurrentProject()).thenReturn(currentProject);
        stubResolvedSource(service, project, mock(IOpenLTable.class));
        var properties = List.of(new TableProperty("state", "AL"));
        var writing = new AtomicInteger();
        var atOnce = new AtomicBoolean();
        when(tablePropertiesService.write(any(), eq(properties))).thenAnswer(write -> {
            if (writing.incrementAndGet() > 1) {
                atOnce.set(true);
            }
            // Long enough that a second write let through would still be here.
            Thread.sleep(50);
            writing.decrementAndGet();
            return "src-id";
        });

        var together = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var answers = pool.invokeAll(Collections.nCopies(2, (Callable<String>) () -> {
                // Waited for with a limit: one of the two failing before the barrier must not hang the build.
                together.await(30, TimeUnit.SECONDS);
                return service.updateTableProperties(project, "src-id", properties, null, null).id();
            }));
            for (var answer : answers) {
                answer.get();
            }
        } finally {
            pool.shutdownNow();
        }

        // Both wrote, one after the other — see WorkbookWrites for what two writes meeting inside one workbook
        // do to it.
        assertFalse(atOnce.get(), "two writes reached the workbook at the same time");
    }

    @Test
    void a_table_written_in_pieces_is_not_written_to() {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var tablePropertiesService = mock(TablePropertiesService.class);
        var service = spy(newCopyService(acl, webStudio, mock(TableCreatorService.class),
                mock(TableCopyService.class), mock(SummaryTableReader.class), tablePropertiesService));
        var project = project(repository(), "PricingProject", "PricingProject");
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var model = stubResolvedSource(service, project, mock(IOpenLTable.class));
        when(model.isTablePart("src-uri")).thenReturn(true);
        var properties = List.of(new TableProperty("state", "AL"));

        var refused = assertThrows(BadRequestException.class,
                () -> service.updateTableProperties(project, "src-id", properties, null, null));

        // The cells such a table is drawn from do not sit together, so there is nowhere to write back into:
        // refused where the table is resolved, rather than left to fail on the grid it is read through.
        assertEquals("openl.error.400.table.partial.message", refused.getErrorCode());
        verifyNoInteractions(tablePropertiesService);
    }

    @Test
    void a_table_written_in_pieces_is_not_taken_up_to_be_edited_either() {
        var acl = mock(RepositoryAclService.class);
        var service = spy(newCopyService(acl, mock(WebStudio.class), mock(TableCreatorService.class),
                mock(TableCopyService.class), mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = project(repository(), "PricingProject", "PricingProject");
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var model = stubResolvedSource(service, project, mock(IOpenLTable.class));
        when(model.isTablePart("src-uri")).thenReturn(true);

        var refused = assertThrows(BadRequestException.class,
                () -> service.getTableEditors(project, "src-id", null, null, null));

        // Asking how the cells are written is the start of writing them, so a table that cannot be written is
        // refused here — rather than answered with editors, and refused the first write made through them.
        assertEquals("openl.error.400.table.partial.message", refused.getErrorCode());
    }

    @Test
    void a_markdown_table_written_in_parts_is_changed_in_the_files_of_its_parts() {
        var acl = mock(RepositoryAclService.class);
        var service = spy(newCopyService(acl, mock(WebStudio.class), mock(TableCreatorService.class),
                mock(TableCopyService.class), mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = project(repository(), "PricingProject", "PricingProject");
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var source = mock(IOpenLTable.class);
        var model = stubResolvedSource(service, project, source);
        var uri = "file:/projects/PricingProject/rules/Rates/rate-part1.md?sheet=Rates&range=A1:B5";
        when(source.getUri()).thenReturn(uri);
        when(model.getModuleInfo().containsTable(uri)).thenReturn(true);
        when(model.isTablePart(uri)).thenReturn(true);

        var refused = assertThrows(BadRequestException.class,
                () -> service.getTableEditors(project, "src-id", null, null, null));

        // Each part is a file of its own, which is changed as text rather than through a workbook
        assertEquals("openl.error.400.table.markdown.partial.message", refused.getErrorCode());
    }

    @Test
    void a_table_of_a_markdown_module_is_written_and_deleted_but_not_styled() {
        var acl = mock(RepositoryAclService.class);
        var tableCopyService = mock(TableCopyService.class);
        var service = spy(newCopyService(acl, mock(WebStudio.class), mock(TableCreatorService.class),
                tableCopyService, mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = project(repository(), "PricingProject", "PricingProject");
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var source = mock(IOpenLTable.class);
        var model = stubResolvedSource(service, project, source);
        var uri = "file:/projects/PricingProject/rules/Base%20Rates.md?sheet=Rates&range=A1:B3";
        when(source.getUri()).thenReturn(uri);
        when(model.getModuleInfo().containsTable(uri)).thenReturn(true);
        var bold = List.<RawTableSourceAction>of(new RawTableSourceAction.Style(new StyleTarget.Cells(0, 0, 1, 1,
                new RawCellStyleInput(null, null, null, true, null, null, null))));

        var styled = assertThrows(BadRequestException.class,
                () -> service.editTableSource(project, "src-id", bold, null, null));

        // The file keeps the values of its table as text and no formatting, so a style reaches no writer: refused,
        // naming the file.
        assertEquals("openl.error.400.table.markdown.style.message", styled.getErrorCode());
        assertArrayEquals(new Object[]{"Base Rates.md"}, styled.getArgs());

        when(source.getVersion()).thenReturn("current");
        var files = (MarkdownTableFiles) ReflectionTestUtils.getField(service, "markdownTableFiles");
        var stale = assertThrows(PreconditionFailedException.class,
                () -> service.deleteTable(project, "src-id", null, "read-before"));

        // A delete based on the table read before another change of it would drop that change: its file stays
        assertEquals("openl.error.412.table.changed.since.read.message", stale.getErrorCode());
        verify(files, never()).delete(any(), any(), any());

        service.deleteTable(project, "src-id", null, "current");

        // A table of a Markdown module is a file of its own, which goes with it
        verify(files).delete(project, model.getModuleInfo(), source);
    }

    @Test
    void a_table_the_compiler_built_to_choose_a_version_is_not_written_to() {
        var acl = mock(RepositoryAclService.class);
        var tablePropertiesService = mock(TablePropertiesService.class);
        var service = spy(newCopyService(acl, mock(WebStudio.class), mock(TableCreatorService.class),
                mock(TableCopyService.class), mock(SummaryTableReader.class), tablePropertiesService));
        var project = project(repository(), "PricingProject", "PricingProject");
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var model = stubResolvedSource(service, project, mock(IOpenLTable.class));
        when(model.isGeneratedTable(any())).thenReturn(true);

        var editors = assertThrows(BadRequestException.class,
                () -> service.getTableEditors(project, "src-id", null, null, null));
        var state = List.of(new TableProperty("state", "AL"));
        var properties = assertThrows(BadRequestException.class,
                () -> service.updateTableProperties(project, "src-id", state, null, null));

        // It is built again from the versions it chooses between, so nothing written to it would last: refused,
        // saying why, before anything is asked of how its cells are written.
        assertEquals("openl.error.400.table.generated.message", editors.getErrorCode());
        assertEquals("openl.error.400.table.generated.message", properties.getErrorCode());
        verifyNoInteractions(tablePropertiesService);
    }

    @Test
    void a_table_the_compiler_built_to_choose_a_version_is_not_copied() {
        var acl = mock(RepositoryAclService.class);
        var tableCopyService = mock(TableCopyService.class);
        var service = spy(newCopyService(acl, mock(WebStudio.class), mock(TableCreatorService.class),
                tableCopyService, mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = project(repository(), "PricingProject", "PricingProject");
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var source = mock(IOpenLTable.class);
        var model = stubResolvedSource(service, project, source);
        when(model.isGeneratedTable(source)).thenReturn(true);
        var request = new CopyTableRequest("Rules", null, null, "CopyName", null);

        var refused = assertThrows(BadRequestException.class, () -> service.copyTable(project, "src-id", request));

        // A copy of it would be a rule nobody wrote: refused, saying why, before any module is opened for it.
        assertEquals("openl.error.400.table.generated.message", refused.getErrorCode());
        verifyNoInteractions(tableCopyService);
        verify(service, never()).openProject(project, "Rules");
    }

    @Test
    void a_table_of_a_project_this_one_depends_on_is_not_taken_up_here() {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var service = spy(newCopyService(acl, webStudio, mock(TableCreatorService.class),
                mock(TableCopyService.class), mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = project(repository(), "PricingProject", "PricingProject");
        when(project.isOpened()).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var model = stubResolvedSource(service, project, mock(IOpenLTable.class));
        // Resolved across dependencies, so it is there to be read — and written in no module of this project.
        when(model.getModuleInfo().containsTable("src-uri")).thenReturn(false);
        when(webStudio.getProjectByName("design", "PricingProject")).thenReturn(emptyModulesDescriptor());

        var refused = assertThrows(NotFoundException.class,
                () -> service.getTableEditors(project, "src-id", null, null, null));

        // The project held for editing would be this one, and the table is another project's: such a table is
        // rendered read-only, so it is refused here rather than offered editors nothing could be written with.
        assertEquals("openl.error.404.table.message", refused.getErrorCode());
    }

    @Test
    void table_properties_are_read_from_the_summary_and_the_properties_service() {
        var summaryTableReader = mock(SummaryTableReader.class);
        var tablePropertiesService = mock(TablePropertiesService.class);
        var service = spy(newCopyService(mock(RepositoryAclService.class), mock(WebStudio.class),
                mock(TableCreatorService.class), mock(TableCopyService.class), summaryTableReader,
                tablePropertiesService));
        var project = mock(RulesProject.class);
        var table = mock(IOpenLTable.class);
        stubResolvedSource(service, project, table);
        var summary = SummaryTableView.builder().name("MyTable").kind(TableKind.RULES).build();
        when(summaryTableReader.read(table)).thenReturn(summary);
        var properties = List.of(new TableProperty("state", "AL"));
        when(tablePropertiesService.read(table)).thenReturn(properties);
        when(table.isVersionable()).thenReturn(true);
        when(table.getName()).thenReturn("MyTable");
        stubHeader(table, "Rules String MyTable(String state)", XlsNodeTypes.XLS_DT);

        var view = service.getTableProperties(project, "src-id");

        assertEquals("MyTable", view.name());
        assertEquals(TableKind.RULES, view.kind());
        assertEquals(properties, view.properties());
        // A rules table carries versions, so the dialog is told which one it stands for and which one is free.
        assertEquals("0.0.1", view.versions().current());
        assertEquals("0.0.2", view.versions().next());
        verify(tablePropertiesService).read(table);
    }

    /** A table a copy cannot be made of is refused before a new module is made for the copy. */
    @Test
    void a_datatype_is_refused_before_a_new_module_is_made_for_its_copy() {
        var creator = mock(TableCreatorService.class);
        var copier = mock(TableCopyService.class);
        var service = spy(newCopyService(mock(RepositoryAclService.class), mock(WebStudio.class), creator, copier,
                mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = mock(RulesProject.class);
        var source = mock(IOpenLTable.class);
        when(source.getType()).thenReturn(XlsNodeTypes.XLS_DATATYPE.toString());
        stubResolvedSource(service, project, source);
        var request = new CopyTableRequest("NewModule", null, "rules/New.xlsx", "PersonCopy", null);

        var refused = assertThrows(BadRequestException.class, () -> service.copyTable(project, "src-id", request));

        assertEquals("openl.error.400.table.copy.kind.not-copyable.message", refused.getErrorCode());
        verifyNoInteractions(creator, copier);
    }

    /** A Conditions table headed by its keyword alone names no table, so the copy dialog asks for a name. */
    @Test
    void a_table_headed_by_its_keyword_alone_is_reported_without_a_name() {
        var summaryTableReader = mock(SummaryTableReader.class);
        var service = spy(newCopyService(mock(RepositoryAclService.class), mock(WebStudio.class),
                mock(TableCreatorService.class), mock(TableCopyService.class), summaryTableReader,
                mock(TablePropertiesService.class)));
        var project = mock(RulesProject.class);
        var table = mock(IOpenLTable.class);
        stubResolvedSource(service, project, table);
        when(summaryTableReader.read(table))
                .thenReturn(SummaryTableView.builder().name("Conditions").kind(TableKind.CONDITIONS).build());
        stubHeader(table, " Conditions ", XlsNodeTypes.XLS_CONDITIONS);

        var view = service.getTableProperties(project, "src-id");

        assertEquals("", view.name());
        assertEquals(TableKind.CONDITIONS, view.kind());
    }

    /** A free-form table of one word keeps that word as its name: it is no keyword. */
    @Test
    void a_free_form_table_of_one_word_keeps_its_name() {
        var summaryTableReader = mock(SummaryTableReader.class);
        var service = spy(newCopyService(mock(RepositoryAclService.class), mock(WebStudio.class),
                mock(TableCreatorService.class), mock(TableCopyService.class), summaryTableReader,
                mock(TablePropertiesService.class)));
        var project = mock(RulesProject.class);
        var table = mock(IOpenLTable.class);
        stubResolvedSource(service, project, table);
        when(summaryTableReader.read(table))
                .thenReturn(SummaryTableView.builder().name("Notes").kind(TableKind.OTHER).build());
        stubHeader(table, "Notes", XlsNodeTypes.XLS_OTHER);

        assertEquals("Notes", service.getTableProperties(project, "src-id").name());
    }

    /** A Test table that names only the table it calls is reported without a name, and one that names itself with it. */
    @ParameterizedTest
    @CsvSource({"Test hello, XLS_TEST_METHOD, ''", "Test hello helloChecks, XLS_TEST_METHOD, helloChecks",
            "Run hello, XLS_RUN_METHOD, ''", "Properties, XLS_PROPERTIES, ''", "Properties Shared, XLS_PROPERTIES, Shared",
            "Environment, XLS_ENVIRONMENT, ''"})
    void a_table_of_an_optional_name_is_reported_with_the_name_it_declares(String header, XlsNodeTypes type,
            String name) {
        var summaryTableReader = mock(SummaryTableReader.class);
        var service = spy(newCopyService(mock(RepositoryAclService.class), mock(WebStudio.class),
                mock(TableCreatorService.class), mock(TableCopyService.class), summaryTableReader,
                mock(TablePropertiesService.class)));
        var project = mock(RulesProject.class);
        var table = mock(IOpenLTable.class);
        stubResolvedSource(service, project, table);
        stubHeader(table, header, type);
        var words = header.split(" ");
        when(summaryTableReader.read(table))
                .thenReturn(SummaryTableView.builder().name(words[words.length - 1]).build());

        assertEquals(name, service.getTableProperties(project, "src-id").name());
    }

    /** A Test table copied without a name or a sheet goes to a sheet named after the table it calls. */
    @Test
    void a_test_copied_without_a_name_goes_to_the_sheet_of_the_table_it_calls() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var tableCreatorService = mock(TableCreatorService.class);
        var tableCopyService = mock(TableCopyService.class);
        var service = spy(newCopyService(acl, webStudio, tableCreatorService, tableCopyService,
                mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = project(repository(), "PricingProject", "PricingProject");
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var source = mock(IOpenLTable.class);
        when(source.getType()).thenReturn(XlsNodeTypes.XLS_TEST_METHOD.toString());
        stubResolvedSource(service, project, source);
        stubHeader(source, "Test hello", XlsNodeTypes.XLS_TEST_METHOD);
        var destModel = mock(ProjectModel.class);
        var destHandle = mock(ProjectHandle.class);
        when(destHandle.awaitCompiled()).thenReturn(destModel);
        doReturn(destHandle).when(service).openProject(project, "Existing");
        var currentProject = mock(RulesProject.class);
        when(webStudio.getCurrentProject()).thenReturn(currentProject);
        var destGrid = mock(XlsSheetGridModel.class);
        when(tableCreatorService.sheetGridModel(destModel, "hello")).thenReturn(destGrid);
        when(tableCopyService.copyInto(eq(source), isNull(), isNull(), eq(destGrid), any(), any()))
                .thenReturn("copy-id");

        var written = service.copyTable(project, "src-id", new CopyTableRequest("Existing", null, null, " ", null));

        // The copy is read back under the name its header gives it.
        assertEquals(new WorkspaceProjectService.WrittenTable("copy-id", "hello"), written);
    }

    /** The header of the table as written, and the type it is compiled as. */
    private static void stubHeader(IOpenLTable table, String header, XlsNodeTypes type) {
        var node = mock(TableSyntaxNode.class);
        var headerNode = mock(HeaderSyntaxNode.class);
        when(table.getSyntaxNode()).thenReturn(node);
        when(node.getNodeType()).thenReturn(type);
        when(node.getHeader()).thenReturn(headerNode);
        when(headerNode.getModule()).thenReturn(new StringSourceCodeModule(header, null));
    }

    @Test
    void copy_table_into_an_existing_module_writes_the_copy_and_returns_its_identifier() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var tableCreatorService = mock(TableCreatorService.class);
        var tableCopyService = mock(TableCopyService.class);
        var service = spy(newCopyService(acl, webStudio, tableCreatorService, tableCopyService,
                mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = project(repository(), "PricingProject", "PricingProject");
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var source = mock(IOpenLTable.class);
        stubResolvedSource(service, project, source);
        var destModel = mock(ProjectModel.class);
        var destHandle = mock(ProjectHandle.class);
        when(destHandle.awaitCompiled()).thenReturn(destModel);
        doReturn(destHandle).when(service).openProject(project, "Existing");
        // Without a module path the copy goes into an existing module, so the current project is locked for the write.
        var currentProject = mock(RulesProject.class);
        when(webStudio.getCurrentProject()).thenReturn(currentProject);
        var destGrid = mock(XlsSheetGridModel.class);
        when(tableCreatorService.sheetGridModel(destModel, "Copies")).thenReturn(destGrid);
        when(tableCopyService.copyInto(eq(source), eq("CopyName"), isNull(), eq(destGrid), any(), any()))
                .thenReturn("copy-id");
        var request = new CopyTableRequest("Existing", "Copies", null, "CopyName", null);

        var copyId = service.copyTable(project, "src-id", request).id();

        // The module is already compiled, so the copy's own identifier is known and returned.
        assertEquals("copy-id", copyId);
        verify(tableCopyService).copyInto(eq(source), eq("CopyName"), isNull(), eq(destGrid), any(), any());
        verify(tableCreatorService, never()).createEmptyModule(any(), any(), any(), any(), any());
    }

    @Test
    void copy_table_into_the_module_of_its_source_lands_on_the_sheet_of_the_source() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var tableCreatorService = mock(TableCreatorService.class);
        var tableCopyService = mock(TableCopyService.class);
        var service = spy(newCopyService(acl, webStudio, tableCreatorService, tableCopyService,
                mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = project(repository(), "PricingProject", "PricingProject");
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var source = mock(IOpenLTable.class);
        var sourceModel = stubResolvedSource(service, project, source);
        when(sourceModel.getModuleInfo().getName()).thenReturn("Rating");
        var node = mock(TableSyntaxNode.class);
        var sheet = mock(XlsSheetSourceCodeModule.class);
        when(source.getSyntaxNode()).thenReturn(node);
        when(node.getXlsSheetSourceCodeModule()).thenReturn(sheet);
        when(sheet.getSheetName()).thenReturn("Rates");
        var destModel = mock(ProjectModel.class);
        var destHandle = mock(ProjectHandle.class);
        when(destHandle.awaitCompiled()).thenReturn(destModel);
        doReturn(destHandle).when(service).openProject(project, "Rating");
        var currentProject = mock(RulesProject.class);
        when(webStudio.getCurrentProject()).thenReturn(currentProject);
        var sourceSheet = mock(XlsSheetGridModel.class);
        when(tableCreatorService.sheetGridModel(destModel, "Rates")).thenReturn(sourceSheet);
        when(tableCopyService.copyInto(eq(source), eq("CopyName"), isNull(), eq(sourceSheet), any(), any()))
                .thenReturn("copy-id");

        var copyId = service.copyTable(project, "src-id", new CopyTableRequest("Rating", null, null, "CopyName", null))
                .id();

        // A new version stands beside the version it was copied from, as the Copy dialog offers, not on a new sheet
        assertEquals("copy-id", copyId);
        verify(tableCreatorService, never()).sheetGridModel(destModel, "CopyName");
    }

    @Test
    void copy_table_of_a_dependency_project_lands_on_a_sheet_named_after_the_copy() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var tableCreatorService = mock(TableCreatorService.class);
        var tableCopyService = mock(TableCopyService.class);
        var service = spy(newCopyService(acl, webStudio, tableCreatorService, tableCopyService,
                mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = project(repository(), "PricingProject", "PricingProject");
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var source = mock(IOpenLTable.class);
        var sourceModel = stubResolvedSource(service, project, source);
        // The table of a dependency is resolved through the module the project opened, which does not hold it
        when(sourceModel.getModuleInfo().getName()).thenReturn("Rating");
        when(sourceModel.getModuleInfo().containsTable("src-uri")).thenReturn(false);
        doReturn(emptyModulesDescriptor()).when(service).getProjectDescriptor(project);
        var node = mock(TableSyntaxNode.class);
        var sheet = mock(XlsSheetSourceCodeModule.class);
        when(source.getSyntaxNode()).thenReturn(node);
        when(node.getXlsSheetSourceCodeModule()).thenReturn(sheet);
        when(sheet.getSheetName()).thenReturn("Library");
        var destModel = mock(ProjectModel.class);
        var destHandle = mock(ProjectHandle.class);
        when(destHandle.awaitCompiled()).thenReturn(destModel);
        doReturn(destHandle).when(service).openProject(project, "Rating");
        var currentProject = mock(RulesProject.class);
        when(webStudio.getCurrentProject()).thenReturn(currentProject);
        var named = mock(XlsSheetGridModel.class);
        when(tableCreatorService.sheetGridModel(destModel, "CopyName")).thenReturn(named);
        when(tableCopyService.copyInto(eq(source), eq("CopyName"), isNull(), eq(named), any(), any()))
                .thenReturn("copy-id");

        var copyId = service.copyTable(project, "src-id", new CopyTableRequest("Rating", null, null, "CopyName", null))
                .id();

        assertEquals("copy-id", copyId);
        verify(tableCreatorService, never()).sheetGridModel(destModel, "Library");
    }

    @Test
    void copy_table_into_the_module_of_its_source_keeps_the_sheet_the_request_names() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var tableCreatorService = mock(TableCreatorService.class);
        var tableCopyService = mock(TableCopyService.class);
        var service = spy(newCopyService(acl, webStudio, tableCreatorService, tableCopyService,
                mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = project(repository(), "PricingProject", "PricingProject");
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var source = mock(IOpenLTable.class);
        var sourceModel = stubResolvedSource(service, project, source);
        when(sourceModel.getModuleInfo().getName()).thenReturn("Rating");
        var destModel = mock(ProjectModel.class);
        var destHandle = mock(ProjectHandle.class);
        when(destHandle.awaitCompiled()).thenReturn(destModel);
        doReturn(destHandle).when(service).openProject(project, "Rating");
        var currentProject = mock(RulesProject.class);
        when(webStudio.getCurrentProject()).thenReturn(currentProject);
        var named = mock(XlsSheetGridModel.class);
        when(tableCreatorService.sheetGridModel(destModel, "Archive")).thenReturn(named);
        when(tableCopyService.copyInto(eq(source), eq("CopyName"), isNull(), eq(named), any(), any()))
                .thenReturn("copy-id");

        var copyId = service.copyTable(project, "src-id",
                new CopyTableRequest("Rating", "Archive", null, "CopyName", null)).id();

        assertEquals("copy-id", copyId);
        verify(source, never()).getSyntaxNode();
    }

    @Test
    void copy_table_rejects_a_new_module_whose_path_another_module_already_declares() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var tableCreatorService = mock(TableCreatorService.class);
        var service = spy(newCopyService(acl, webStudio, tableCreatorService, mock(TableCopyService.class),
                mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = project(repository(), "PricingProject", "PricingProject");
        var descriptor = new ProjectDescriptor();
        descriptor.setName("PricingProject");
        var existing = new Module();
        existing.setName("Other");
        existing.setRulesRootPath("rules/Shared.xlsx");
        descriptor.setModules(new ArrayList<>(List.of(existing)));
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        when(project.isOpened()).thenReturn(true);
        when(webStudio.getProjectByName("design", "PricingProject")).thenReturn(descriptor);
        stubResolvedSource(service, project, mock(IOpenLTable.class));
        when(project.isLockedByMe()).thenReturn(false, true);
        // A free name but a path another module already declares — the collision is on the path, not the name.
        var request = new CopyTableRequest("NewModule", null, "rules/Shared.xlsx", "CopyName", null);

        var exception = assertThrows(ConflictException.class, () -> service.copyTable(project, "src-id", request));

        assertEquals("openl.error.409.table.new-module.exists.message", exception.getErrorCode());
        verify(tableCreatorService, never()).createEmptyModule(any(), any(), any(), any(), any());
    }

    /**
     * A module folder reads every Markdown file under it, so a new module folder inside or around it would share its
     * files; the same folder written with a slash at its end is the folder already declared.
     */
    @ParameterizedTest
    @CsvSource({
        "rules/Rates/, openl.error.409.table.new-module.exists.message",
        "rules/Rates/New, openl.error.409.table.new-module.nested.message",
        "rules, openl.error.409.table.new-module.nested.message"})
    void copy_table_rejects_a_new_module_folder_inside_or_around_a_module_folder(String modulePath, String code) {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var tableCreatorService = mock(TableCreatorService.class);
        var service = spy(newCopyService(acl, webStudio, tableCreatorService, mock(TableCopyService.class),
                mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = project(repository(), "PricingProject", "PricingProject");
        var descriptor = new ProjectDescriptor();
        descriptor.setName("PricingProject");
        var existing = new Module();
        existing.setName("Rates");
        existing.setRulesRootPath("rules/Rates");
        descriptor.setModules(new ArrayList<>(List.of(existing)));
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        when(project.isOpened()).thenReturn(true);
        when(webStudio.getProjectByName("design", "PricingProject")).thenReturn(descriptor);
        stubResolvedSource(service, project, mock(IOpenLTable.class));
        when(project.isLockedByMe()).thenReturn(false, true);
        var request = new CopyTableRequest("NewModule", null, modulePath, "CopyName", null);

        var exception = assertThrows(ConflictException.class, () -> service.copyTable(project, "src-id", request));

        assertEquals(code, exception.getErrorCode());
        verify(tableCreatorService, never()).newMarkdownModule(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void putting_a_table_down_gives_the_project_back_when_there_is_nothing_left_to_protect() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class));
        var project = project(repository(), "PricingProject", "PricingProject");

        // The reader stopped editing and wrote nothing: this is the editor's own close, which anybody may do.
        service.stopEditing(project);

        verify(project).releaseMyLock();
        verify(project, never()).forceUnlock();
    }

    @Test
    void a_project_holding_changes_of_its_own_stays_locked_when_the_table_is_put_down() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class));
        var project = project(repository(), "PricingProject", "PricingProject");
        // Saved into the workspace and not yet committed — exactly what the lock is there to protect, and the
        // rule the old editor released on: tryUnlock let a lock go only where the project was unmodified.
        when(project.isModified()).thenReturn(true);

        service.stopEditing(project);

        verify(project, never()).releaseMyLock();
        verify(project, never()).forceUnlock();
    }

    @Test
    void putting_a_table_down_never_takes_a_project_away_from_the_user_holding_it() throws Exception {
        var service = newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class));
        var project = project(repository(), "PricingProject", "PricingProject");

        service.stopEditing(project);

        // An Edit refused a moment ago still closes the editor, and that must leave the holder's reservation
        // exactly where it is. So the release asked for is the one that lets a lock go only where it is this
        // user's; the bare unlock beneath it deletes whosever lock stands there.
        verify(project).releaseMyLock();
        verify(project, never()).unlock();
        verify(project, never()).forceUnlock();
    }

    @Test
    void a_lock_of_another_user_is_broken_by_an_administrator() {
        var project = project(repository(), "PricingProject", "PricingProject");

        var eventPublisher = unlockAsAdministrator(project, lockOf("jsmith"));

        var captor = forClass(AuditEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertEquals(AuditAction.PROJECT_UNLOCKED, captor.getValue().action());
        assertEquals("PricingProject", captor.getValue().target());
        assertEquals("jsmith", captor.getValue().details().get("lockedBy"));
    }

    @Test
    void an_administrator_releasing_their_own_lock_breaks_no_lock() {
        var project = project(repository(), "PricingProject", "PricingProject");
        var lock = lockOf("admin");
        when(project.isLockedByMe(lock)).thenReturn(true);

        verify(unlockAsAdministrator(project, lock), never()).publishEvent(any());
    }

    @Test
    void a_project_nobody_holds_is_unlocked_without_an_event() {
        var project = project(repository(), "PricingProject", "PricingProject");

        verify(unlockAsAdministrator(project, LockInfo.NO_LOCK), never()).publishEvent(any());
    }

    /**
     * Breaks the lock on a project as an administrator and checks that it is gone. Answers the publisher the service
     * announces its audit events to.
     */
    private static ApplicationEventPublisher unlockAsAdministrator(RulesProject project, LockInfo lock) {
        var acl = mock(RepositoryAclService.class);
        var eventPublisher = mock(ApplicationEventPublisher.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class), null, mock(ProjectStateValidator.class),
                mock(WebStudio.class), mock(AclProjectsHelper.class), eventPublisher);
        when(project.getLockInfo()).thenReturn(lock);
        when(acl.isGranted(project, List.of(BasePermission.ADMINISTRATION))).thenReturn(true);

        service.unlockProject(project);

        verify(project).forceUnlock();
        return eventPublisher;
    }

    private static LockInfo lockOf(String userName) {
        var lock = mock(LockInfo.class);
        when(lock.isLocked()).thenReturn(true);
        when(lock.getLockedBy()).thenReturn(userName);
        return lock;
    }

    @Test
    void breaking_a_lock_takes_administration_rights() {
        var acl = mock(RepositoryAclService.class);
        var service = newService(acl, mock(ProtectedBranchBypassService.class));
        var project = project(repository(), "PricingProject", "PricingProject");

        assertThrows(ForbiddenException.class, () -> service.unlockProject(project));

        verify(project, never()).forceUnlock();
    }

    @Test
    void a_formatting_failing_halfway_has_every_module_read_from_its_file_again(@TempDir Path dir) throws Exception {
        var acl = mock(RepositoryAclService.class);
        var webStudio = mock(WebStudio.class);
        var service = spy(newCopyService(acl, webStudio, mock(TableCreatorService.class),
                mock(TableCopyService.class), mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = project(repository(), "PricingProject", "PricingProject");
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var compiled = TableTestProjects.projectModel(dir, "Model", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "Datatype Person");
            TableTestProjects.row(sheet, 2, 1, "String", "name");
        });
        // The Datatype after the one formatted first is a table of another module that cannot be written.
        var broken = datatype("broken");
        var brokenGrid = mock(IGridTable.class);
        var grid = mock(IGrid.class);
        when(brokenGrid.getGrid()).thenReturn(grid);
        doThrow(new IllegalStateException("The sheet cannot be written")).when(brokenGrid).edit();
        when(broken.getGridTable()).thenReturn(brokenGrid);
        var person = TableTestProjects.table(compiled, "Person").getSyntaxNode();
        stubCompiledProject(service, project, new LinkedHashSet<>(List.of(person, broken)));

        assertThrows(IllegalStateException.class, () -> service.formatProject(project));

        // The first table was formatted and not saved: what the session holds of it is read from its file again, once.
        verify(webStudio).reset(project.getProjectId());
        verify(webStudio, never()).rebuildCurrentModule();
    }

    @Test
    void formatting_reaches_every_table_but_a_partial_one(@TempDir Path dir) throws Exception {
        var acl = mock(RepositoryAclService.class);
        var service = spy(newCopyService(acl, mock(WebStudio.class), mock(TableCreatorService.class),
                mock(TableCopyService.class), mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = project(repository(), "PricingProject", "PricingProject");
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var compiled = TableTestProjects.projectModel(dir, "Model", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "Datatype Person");
            TableTestProjects.row(sheet, 2, 1, "String", "name");
            TableTestProjects.row(sheet, 5, 1, "Datatype Code <String>");
            TableTestProjects.row(sheet, 6, 1, "A");
            TableTestProjects.row(sheet, 9, 1, "Data Person people");
            TableTestProjects.row(sheet, 10, 1, "name");
            TableTestProjects.row(sheet, 11, 1, "Name");
            TableTestProjects.row(sheet, 14, 1, "Spreadsheet SpreadsheetResult Premium()");
            TableTestProjects.row(sheet, 15, 1, "Step", "Formula");
            TableTestProjects.row(sheet, 16, 1, "Total", "= 1");
            TableTestProjects.row(sheet, 19, 1, "Method String answer()");
            TableTestProjects.row(sheet, 20, 1, "return \"yes\";");
            TableTestProjects.row(sheet, 23, 1, "SimpleRules String Greeting(Integer hour)");
            TableTestProjects.row(sheet, 24, 1, "Hour", "Greeting");
            TableTestProjects.row(sheet, 25, 1, "< 12", "Good Morning");
            TableTestProjects.row(sheet, 28, 1, "Notes on the model");
            TableTestProjects.row(sheet, 29, 1, "Written by hand");
        });
        // A Datatype gathered from partial tables stands on a grid made of them.
        var part = datatype("part");
        var partGrid = mock(IGridTable.class);
        var composite = mock(CompositeGrid.class);
        when(partGrid.getGrid()).thenReturn(composite);
        when(part.getGridTable()).thenReturn(partGrid);
        // A table of a Markdown module keeps no formatting.
        var markdown = datatype("Model/Driver.md?sheet=Model&range=A1:B2");
        var nodes = new LinkedHashSet<>(compiled.getAllTableSyntaxNodes());
        nodes.add(part);
        nodes.add(markdown);
        var model = stubCompiledProject(service, project, nodes);

        var result = service.formatProject(project);

        // The notes are of the type Other, which is not formatted, and the Markdown table is not even skipped.
        var formatted = List.of("Person", "Code", "people", "Premium", "answer", "Greeting").stream()
                .map(name -> TableTestProjects.table(compiled, name).getSyntaxNode().getId())
                .toList();
        assertEquals(formatted, result.formatted());
        assertEquals(List.of("part"), result.skipped());
        // The other modules are compiled as dependencies of the one open: the workbook of each table formatted is
        // listened to first, and a table left as it is has nothing written.
        var module = service.getProjectDescriptor(project).getModules().getFirst();
        verify(model).initProjectHistory(TableTestProjects.table(compiled, "Person").getSyntaxNode(), module);
        verify(model, never()).initProjectHistory(eq(part), any());
        verify(model, never()).initProjectHistory(eq(markdown), any());
        // The workbook is saved with the style of each role: the header of a table is its Title.
        try (var in = Files.newInputStream(dir.resolve("Model.xlsx")); var saved = new XSSFWorkbook(in)) {
            var header = saved.getSheet("Model").getRow(1).getCell(1).getCellStyle().getCoreXf();
            var title = saved.getStylesSource().getCTStylesheet().getCellStyles().getCellStyleList().stream()
                    .filter(named -> named.getXfId() == header.getXfId())
                    .findFirst()
                    .orElseThrow();
            assertEquals("Title", title.getName());
        }
    }

    @Test
    void formatting_compiles_a_project_compiled_only_in_part_whole_first(@TempDir Path dir) throws Exception {
        var acl = mock(RepositoryAclService.class);
        var service = spy(newCopyService(acl, mock(WebStudio.class), mock(TableCreatorService.class),
                mock(TableCopyService.class), mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = project(repository(), "PricingProject", "PricingProject");
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var compiled = TableTestProjects.projectModel(dir, "Model", sheet -> {
            TableTestProjects.row(sheet, 1, 1, "Datatype Person");
            TableTestProjects.row(sheet, 2, 1, "String", "name");
        });
        var person = TableTestProjects.table(compiled, "Person").getSyntaxNode();
        var model = stubCompiledProject(service, project, new LinkedHashSet<>(List.of(person)));
        // The open module compiles alone: the other modules are compiled once the project is.
        when(model.isProjectCompilationCompleted()).thenReturn(false, true);

        var result = service.formatProject(project);

        var order = inOrder(model);
        order.verify(model).compileProject(true, false);
        order.verify(model).getAllTableSyntaxNodes();
        assertEquals(List.of(person.getId()), result.formatted());
    }

    @Test
    void formatting_refuses_a_project_whose_compilation_was_stopped() {
        var acl = mock(RepositoryAclService.class);
        var service = spy(newCopyService(acl, mock(WebStudio.class), mock(TableCreatorService.class),
                mock(TableCopyService.class), mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = project(repository(), "PricingProject", "PricingProject");
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var model = stubCompiledProject(service, project, new LinkedHashSet<>());
        // A compilation the reader stopped is not started again, so the project stays compiled in part.
        when(model.isProjectCompilationCompleted()).thenReturn(false);

        var refused = assertThrows(ConflictException.class, () -> service.formatProject(project));

        assertEquals("openl.error.409.table.format.project.stopped.message", refused.getErrorCode());
        verify(model, never()).getAllTableSyntaxNodes();
    }

    @Test
    void formatting_compiles_a_project_written_to_since_it_was_compiled_from_its_workbooks_again() throws Exception {
        var acl = mock(RepositoryAclService.class);
        var service = spy(newCopyService(acl, mock(WebStudio.class), mock(TableCreatorService.class),
                mock(TableCopyService.class), mock(SummaryTableReader.class), mock(TablePropertiesService.class)));
        var project = project(repository(), "PricingProject", "PricingProject");
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        var model = stubCompiledProject(service, project, new LinkedHashSet<>());
        // A write left a workbook of the project compiled as it stood before the write.
        when(model.isWrittenSinceCompiled()).thenReturn(true);

        var result = service.formatProject(project);

        // The module is built from its workbooks again, as Verify builds it, and the project is read once built.
        var order = inOrder(model, service);
        order.verify(model).reset(ReloadType.RELOAD);
        order.verify(service).openProject(project);
        order.verify(model).getAllTableSyntaxNodes();
        assertEquals(List.of(), result.formatted());
    }

    @Test
    void an_upload_into_an_opened_project_is_formatted_once_the_project_compiles_whole(@TempDir Path dir) {
        var uploads = mock(UploadFormatting.class);
        var uploaded = List.of("rules/Rules.xlsx");
        when(uploads.formats(uploaded)).thenReturn(true);
        var service = spy(serviceFormattingUploads(mock(WebStudio.class), uploads));
        var project = project(repository(), "PricingProject", "PricingProject");
        var model = stubCompiledProject(service, project, new LinkedHashSet<>());
        service.getProjectDescriptor(project).setProjectFolder(dir);
        // The open module compiles alone: the other modules are compiled once the project is.
        when(model.isProjectCompilationCompleted()).thenReturn(false, true);

        service.formatUploaded(project, uploaded);

        var order = inOrder(model, uploads);
        order.verify(model).compileProject(true, false);
        order.verify(uploads).formatOpened(model.getAllTableSyntaxNodes(), dir, uploaded);
    }

    /** The files are stored: the request is not refused for another project while it waits for the compilation. */
    @Test
    void an_upload_waits_for_the_compilation_as_a_write_does(@TempDir Path dir) {
        var uploads = mock(UploadFormatting.class);
        when(uploads.formats(any())).thenReturn(true);
        var writes = spy(new WorkbookWrites());
        var webStudio = mock(WebStudio.class);
        var service = spy(serviceFormattingUploads(webStudio, uploads));
        when(webStudio.getWorkbookWrites()).thenReturn(writes);
        var project = project(repository(), "PricingProject", "PricingProject");
        stubCompiledProject(service, project, new LinkedHashSet<>());
        service.getProjectDescriptor(project).setProjectFolder(dir);

        service.formatUploaded(project, List.of("Rules.xlsx"));

        var order = inOrder(writes, service);
        order.verify(writes).writing(any());
        order.verify(service).openProject(project);
    }

    @Test
    void an_upload_of_the_module_open_is_formatted_in_the_compile_of_that_module(@TempDir Path dir) {
        var uploads = mock(UploadFormatting.class);
        var uploaded = List.of("Rules.xlsx");
        when(uploads.formats(uploaded)).thenReturn(true);
        var service = spy(serviceFormattingUploads(mock(WebStudio.class), uploads));
        var project = project(repository(), "PricingProject", "PricingProject");
        var model = stubCompiledProject(service, project, new LinkedHashSet<>());
        service.getProjectDescriptor(project).setProjectFolder(dir);
        var open = new TableSyntaxNode[]{datatype("person")};
        when(model.getTableSyntaxNodes()).thenReturn(open);
        var module = mock(Module.class);
        when(model.getModuleInfo()).thenReturn(module);
        when(uploads.compiledIn(module, dir, uploaded)).thenReturn(true);
        when(model.isProjectCompilationCompleted()).thenReturn(false);

        service.formatUploaded(project, uploaded);

        // Update replaces the workbook of the module open: the session compiled it, and nothing more is compiled.
        verify(model, never()).compileProject(anyBoolean(), anyBoolean());
        verify(uploads).formatOpened(List.of(open), dir, uploaded);
    }

    @Test
    void an_upload_with_nothing_to_format_compiles_nothing() {
        var uploads = mock(UploadFormatting.class);
        var service = spy(serviceFormattingUploads(mock(WebStudio.class), uploads));
        var project = project(repository(), "PricingProject", "PricingProject");

        service.formatUploaded(project, List.of("notes.txt"));

        verify(service, never()).openProject(project);
        verify(uploads, never()).formatOpened(any(), any(), any());
    }

    @Test
    void an_upload_into_a_project_whose_compilation_was_stopped_stays_as_uploaded() {
        var uploads = mock(UploadFormatting.class);
        when(uploads.formats(any())).thenReturn(true);
        var service = spy(serviceFormattingUploads(mock(WebStudio.class), uploads));
        var project = project(repository(), "PricingProject", "PricingProject");
        var model = stubCompiledProject(service, project, new LinkedHashSet<>());
        when(model.isProjectCompilationCompleted()).thenReturn(false);

        service.formatUploaded(project, List.of("Rules.xlsx"));

        verify(uploads, never()).formatOpened(any(), any(), any());
    }

    /** The files of the same names on the other branch are not the ones uploaded. */
    @Test
    void an_upload_into_a_project_switched_to_another_branch_meanwhile_stays_as_uploaded() {
        var uploads = mock(UploadFormatting.class);
        when(uploads.formats(any())).thenReturn(true);
        var service = spy(serviceFormattingUploads(mock(WebStudio.class), uploads));
        var project = project(repository(), "PricingProject", "PricingProject");
        stubCompiledProject(service, project, new LinkedHashSet<>());
        when(project.getBranch()).thenReturn("main", "feature");

        service.formatUploaded(project, List.of("Rules.xlsx"));

        verify(service, never()).openProject(project);
        verify(uploads, never()).formatOpened(any(), any(), any());
    }

    @Test
    void an_upload_failing_to_be_formatted_stays_as_uploaded_and_the_workbooks_are_read_again() {
        var uploads = mock(UploadFormatting.class);
        when(uploads.formats(any())).thenReturn(true);
        doThrow(new UncheckedIOException(new IOException("The disk is full")))
                .when(uploads).formatOpened(any(), any(), any());
        var webStudio = mock(WebStudio.class);
        var service = spy(serviceFormattingUploads(webStudio, uploads));
        var project = project(repository(), "PricingProject", "PricingProject");
        stubCompiledProject(service, project, new LinkedHashSet<>());

        assertDoesNotThrow(() -> service.formatUploaded(project, List.of("Rules.xlsx")));

        verify(webStudio).reset(project.getProjectId());
    }

    /** A Datatype of the project that only tells its kind, its header, its address and its identifier. */
    private static TableSyntaxNode datatype(String id) {
        var node = datatypeNode("Datatype " + id);
        when(node.getUri()).thenReturn(id);
        when(node.getId()).thenReturn(id);
        return node;
    }

    /** Stubs the project as compiled with the given tables, every one of them in a module of the project. */
    private static ProjectModel stubCompiledProject(WorkspaceProjectService service, RulesProject project,
                                                    Set<TableSyntaxNode> nodes) {
        when(project.isOpened()).thenReturn(true);
        var model = mock(ProjectModel.class);
        when(model.getAllTableSyntaxNodes()).thenReturn(nodes);
        when(model.getTableSyntaxNodes()).thenReturn(new TableSyntaxNode[0]);
        when(model.isProjectCompilationCompleted()).thenReturn(true);
        var handle = mock(ProjectHandle.class);
        when(handle.awaitCompiled()).thenReturn(model);
        doReturn(handle).when(service).openProject(project);
        var module = mock(Module.class);
        when(module.containsTable(any())).thenReturn(true);
        var descriptor = new ProjectDescriptor();
        descriptor.setModules(List.of(module));
        doReturn(descriptor).when(service).getProjectDescriptor(project);
        return model;
    }

    /** Stubs the source-resolution chain so {@code getOpenLTable(project, "src-id")} returns {@code source}. */
    private ProjectModel stubResolvedSource(WorkspaceProjectService service,
                                            RulesProject project,
                                            IOpenLTable source) {
        var handle = mock(ProjectHandle.class);
        var model = mock(ProjectModel.class);
        when(handle.awaitCompiled()).thenReturn(model);
        when(model.getTableById("src-id")).thenReturn(source);
        when(model.getTableSyntaxNodes()).thenReturn(new TableSyntaxNode[0]);
        when(source.getId()).thenReturn("src-id");
        when(source.getUri()).thenReturn("src-uri");
        if (source.getType() == null) {
            // A source of no kind of its own is a decision table, which can be copied.
            when(source.getType()).thenReturn(XlsNodeTypes.XLS_DT.toString());
        }
        var moduleInfo = mock(Module.class);
        when(model.getModuleInfo()).thenReturn(moduleInfo);
        when(moduleInfo.containsTable("src-uri")).thenReturn(true);
        doReturn(handle).when(service).openProject(project);
        return model;
    }

    private static ProjectDescriptor emptyModulesDescriptor() {
        var descriptor = new ProjectDescriptor();
        descriptor.setName("PricingProject");
        descriptor.setModules(new ArrayList<>());
        return descriptor;
    }

    @Test
    void the_types_of_a_project_are_read_from_its_compiled_model() {
        var service = spy(newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class)));
        var project = mock(RulesProject.class);
        stubCompiledProject(service, project, Set.of());

        assertTrue(service.getTypes(project).isEmpty());

        // The types are those of the compiled project, so the answer opens it and waits for its compilation.
        verify(service).openProject(project);
    }

    @Test
    void a_project_declaring_no_module_names_no_type_and_is_not_opened() {
        var service = spy(newService(mock(RepositoryAclService.class), mock(ProtectedBranchBypassService.class)));
        var project = mock(RulesProject.class);
        doReturn(emptyModulesDescriptor()).when(service).getProjectDescriptor(project);

        assertTrue(service.getTypes(project).isEmpty());

        verify(service, never()).openProject(project);
    }

    @Test
    void created_table_is_found_when_its_name_is_longer_than_a_shortened_one() {
        var summaryTableReader = mock(SummaryTableReader.class);
        var service = spy(newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                mock(WebStudio.class),
                mock(AclProjectsHelper.class),
                mock(TableCreatorService.class),
                summaryTableReader));
        var project = mock(RulesProject.class);
        var projectModel = mock(ProjectModel.class);
        var handle = mock(ProjectHandle.class);
        var openLTable = mock(IOpenLTable.class);
        // Longer than the 57 characters a shortened display name keeps.
        var longName = "A".repeat(60);
        var expected = SummaryTableView.builder()
                .id("created-id")
                .tableType("RawSource")
                .kind(TableKind.DATATYPE)
                .name(longName)
                .build();
        when(handle.awaitCompiled()).thenReturn(projectModel);
        when(projectModel.search(any(), eq(SearchScope.CURRENT_MODULE))).thenReturn(List.of(openLTable));
        when(summaryTableReader.read(openLTable)).thenReturn(expected);
        doReturn(handle).when(service).openProject(project, "Main");

        var created = service.getCreatedTable(project, "Main", null, longName);

        assertEquals(expected, created);
        // The search narrows by substring. Shortening the name appends a mark the table's own display name never
        // carries, so searching for the shortened form would find nothing and answer a successful create with no
        // table at all.
        var selector = forClass(Predicate.class);
        verify(projectModel).search(selector.capture(), eq(SearchScope.CURRENT_MODULE));
        assertTrue(selector.getValue().test(datatypeNode("Datatype " + longName)));
    }

    @Test
    void tables_of_one_module_are_answered_without_waiting_for_the_rest_of_the_project() {
        var summaryTableReader = mock(SummaryTableReader.class);
        var webStudio = mock(WebStudio.class);
        var service = spy(newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                mock(TableCreatorService.class),
                summaryTableReader));
        var projectModel = mock(ProjectModel.class);
        var job = mock(CompilationJob.class);
        var registry = mock(CompilationJobRegistry.class);
        var openLTable = mock(IOpenLTable.class);
        var expected = SummaryTableView.builder().id("id").name("Greeting").build();
        var project = openedProject(webStudio, projectModel, "Pricing", "Claims");
        doReturn(registry).when(service).getCompilationJobRegistry();
        when(registry.acquire(any(), any())).thenReturn(job);
        when(projectModel.search(any(), eq(SearchScope.CURRENT_MODULE))).thenReturn(List.of(openLTable));
        // Read with what the module knows about the versions of its tables, so one version is told from another.
        when(summaryTableReader.read(eq(openLTable), any())).thenReturn(expected);

        var tables = service.getTables(project,
                ProjectTableCriteriaQuery.builder().module("Claims").build(),
                Pageable.unpaged());

        assertEquals(List.of(expected), tables.getContent());
        // The module asked for is compiled by opening it, so its tables are ready. Joining the project's
        // compilation would hold the answer back for every other module of the project as well.
        verify(job, never()).future();
        verify(webStudio).init("design", "main", "Pricing", "Claims");
    }

    @Test
    void tables_are_listed_by_name_unless_the_order_of_the_module_is_asked_for() {
        var summaryTableReader = mock(SummaryTableReader.class);
        var webStudio = mock(WebStudio.class);
        var service = spy(newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                mock(TableCreatorService.class),
                summaryTableReader));
        var projectModel = mock(ProjectModel.class);
        var registry = mock(CompilationJobRegistry.class);
        var job = mock(CompilationJob.class);
        var project = openedProject(webStudio, projectModel, "Pricing", "Claims");
        doReturn(registry).when(service).getCompilationJobRegistry();
        when(registry.acquire(any(), any())).thenReturn(job);

        // Two tables the module holds in an order its names do not give.
        var second = mock(IOpenLTable.class);
        var first = mock(IOpenLTable.class);
        var zebra = SummaryTableView.builder().id("2").name("Zebra").build();
        var alpha = SummaryTableView.builder().id("1").name("Alpha").build();
        when(summaryTableReader.read(eq(second), any())).thenReturn(zebra);
        when(summaryTableReader.read(eq(first), any())).thenReturn(alpha);
        when(projectModel.search(any(), eq(SearchScope.CURRENT_MODULE))).thenReturn(List.of(second, first));

        var asked = ProjectTableCriteriaQuery.builder().module("Claims");
        assertEquals(List.of(alpha, zebra),
                service.getTables(project, asked.build(), Pageable.unpaged()).getContent(),
                "a list read by a reader looking for one table is read by name");
        assertEquals(List.of(zebra, alpha),
                service.getTables(project, asked.sort(TableSort.POSITION).build(), Pageable.unpaged())
                        .getContent(),
                "the order the module is written in is answered as it stands");
        // The module is asked the same way either time: it hands its tables over as the compiler read them,
        // and putting them in a reader's order is the listing's own doing.
        verify(projectModel, times(2)).search(any(), eq(SearchScope.CURRENT_MODULE));
    }

    @Test
    void tables_of_an_unknown_module_are_not_found() {
        var webStudio = mock(WebStudio.class);
        var service = newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                mock(TableCreatorService.class),
                mock(SummaryTableReader.class));
        var project = openedProject(webStudio, mock(ProjectModel.class), "Pricing", "Claims");

        var query = ProjectTableCriteriaQuery.builder().module("Absent").build();
        var unpaged = Pageable.unpaged();

        var error = assertThrows(NotFoundException.class, () -> service.getTables(project, query, unpaged));
        assertEquals("openl.error.404.project.module.identifier.message", error.getErrorCode());
        verify(webStudio, never()).init(any(), any(), any(), any());
    }

    @Test
    void compiling_a_module_hands_the_work_over_instead_of_doing_it_on_the_spot() {
        var launcher = mock(ModuleCompilationLauncher.class);
        var webStudio = mock(WebStudio.class);
        var service = spy(serviceCompilingWith(webStudio, launcher));
        var registry = mock(CompilationJobRegistry.class);
        var project = openedProject(webStudio, mock(ProjectModel.class), "Pricing", "Claims");
        doReturn(registry).when(service).getCompilationJobRegistry();

        service.compileModule(project, "Claims", false);

        // Compiling a module takes minutes, so the request is answered as soon as the work is handed over.
        verify(webStudio, never()).init(any(), any(), any(), any());
        var work = forClass(Runnable.class);
        verify(launcher).launch(same(webStudio), any(), eq("Claims"), work.capture());

        // The studio the work opens the module against was resolved here, where the session is in reach.
        work.getValue().run();
        verify(webStudio).init("design", "main", "Pricing", "Claims");
        // The session's own registry is not carried along: asking it for a compilation job from a thread with no
        // session fails, and a read of the project status registers the compilation itself when it is asked about it.
        verify(registry, never()).acquire(any(), any());
    }

    @Test
    void a_module_is_compiled_in_the_branch_the_project_is_on_when_its_turn_comes() {
        var launcher = mock(ModuleCompilationLauncher.class);
        var webStudio = mock(WebStudio.class);
        var service = spy(serviceCompilingWith(webStudio, launcher));
        var project = openedProject(webStudio, mock(ProjectModel.class), "Pricing", "Claims");
        service.compileModule(project, "Claims", false);
        var work = forClass(Runnable.class);
        verify(launcher).launch(same(webStudio), any(), eq("Claims"), work.capture());

        var switched = openedProject(webStudio, mock(ProjectModel.class), "Pricing", "Claims");
        when(switched.getBranch()).thenReturn("feature");
        when(webStudio.takeTurn(project)).thenReturn(switched);
        work.getValue().run();

        verify(webStudio).init("design", "feature", "Pricing", "Claims");
    }

    @Test
    void a_module_the_branch_switched_to_does_not_declare_is_not_compiled() {
        var launcher = mock(ModuleCompilationLauncher.class);
        var webStudio = mock(WebStudio.class);
        var service = spy(serviceCompilingWith(webStudio, launcher));
        var project = openedProject(webStudio, mock(ProjectModel.class), "Pricing", "Claims");
        service.compileModule(project, "Claims", true);
        var work = forClass(Runnable.class);
        verify(launcher).launch(same(webStudio), any(), eq("Claims"), work.capture());

        openedProject(webStudio, mock(ProjectModel.class), "Pricing", "Renewals");

        assertThrows(NotFoundException.class, work.getValue()::run);
        verify(webStudio, never()).init(any(), any(), any(), any());
    }

    @Test
    void a_refresh_asks_for_the_module_to_be_built_again_rather_than_left_as_it_is() throws Exception {
        var launcher = mock(ModuleCompilationLauncher.class);
        var webStudio = mock(WebStudio.class);
        var service = spy(serviceCompilingWith(webStudio, launcher));
        var projectModel = mock(ProjectModel.class);
        var registry = mock(CompilationJobRegistry.class);
        var project = openedProject(webStudio, projectModel, "Pricing", "Claims");
        doReturn(registry).when(service).getCompilationJobRegistry();

        service.compileModule(project, "Claims", true);

        var work = forClass(Runnable.class);
        verify(launcher).launch(same(webStudio), any(), eq("Claims"), work.capture());
        work.getValue().run();

        // Opening a module already open compiles nothing, so a refresh has to say that the module is to be
        // built again from the workbook.
        verify(projectModel).reset(eq(ReloadType.RELOAD), any(Module.class));
        // And asking for it afresh is the manual compilation Verify stands for, which is what clears a module
        // left waiting because automatic compilation is off.
        verify(webStudio).invokeManualCompile();
    }

    @Test
    void reading_a_module_compiles_nothing_the_reader_did_not_ask_to_be_compiled() {
        var launcher = mock(ModuleCompilationLauncher.class);
        var webStudio = mock(WebStudio.class);
        var service = spy(serviceCompilingWith(webStudio, launcher));
        var project = openedProject(webStudio, mock(ProjectModel.class), "Pricing", "Claims");
        doReturn(mock(CompilationJobRegistry.class)).when(service).getCompilationJobRegistry();

        service.compileModule(project, "Claims", false);

        // The screen re-reading a table it has just written asks for what is there, not for the module to be
        // built — with automatic compilation off that is the wait the setting exists to avoid.
        verify(webStudio, never()).invokeManualCompile();
    }

    @Test
    void a_refresh_in_a_session_holding_no_project_compiles_the_module_instead_of_resetting() throws Exception {
        var launcher = mock(ModuleCompilationLauncher.class);
        var webStudio = mock(WebStudio.class);
        var service = spy(serviceCompilingWith(webStudio, launcher));
        var projectModel = mock(ProjectModel.class);
        var registry = mock(CompilationJobRegistry.class);
        var project = openedProject(webStudio, projectModel, "Pricing", "Claims");
        // The session has opened nothing: a page refreshed after the session was renewed asks for the module
        // to be built again before ever opening it.
        when(webStudio.getCurrentProject()).thenReturn(null);
        doReturn(registry).when(service).getCompilationJobRegistry();

        service.compileModule(project, "Claims", true);

        var work = forClass(Runnable.class);
        verify(launcher).launch(same(webStudio), any(), eq("Claims"), work.capture());
        work.getValue().run();

        // Nothing is compiled in such a session, so the open below reads the workbook — which is what the
        // refresh asked for. A reset would look for the history folder of a project the session does not hold.
        verify(projectModel, never()).reset(any(), any());
        verify(webStudio).init("design", "main", "Pricing", "Claims");
    }

    @Test
    void opening_a_module_leaves_what_is_already_compiled_alone() throws Exception {
        var launcher = mock(ModuleCompilationLauncher.class);
        var webStudio = mock(WebStudio.class);
        var service = spy(serviceCompilingWith(webStudio, launcher));
        var projectModel = mock(ProjectModel.class);
        var registry = mock(CompilationJobRegistry.class);
        var project = openedProject(webStudio, projectModel, "Pricing", "Claims");
        doReturn(registry).when(service).getCompilationJobRegistry();

        service.compileModule(project, "Claims", false);

        var work = forClass(Runnable.class);
        verify(launcher).launch(same(webStudio), any(), eq("Claims"), work.capture());
        work.getValue().run();

        verify(projectModel, never()).reset(any(), any());
    }

    @Test
    void compiling_an_unknown_module_is_not_found() {
        var launcher = mock(ModuleCompilationLauncher.class);
        var webStudio = mock(WebStudio.class);
        var service = serviceCompilingWith(webStudio, launcher);
        var project = openedProject(webStudio, mock(ProjectModel.class), "Pricing", "Claims");

        var error = assertThrows(NotFoundException.class, () -> service.compileModule(project, "Absent", false));

        assertEquals("openl.error.404.project.module.identifier.message", error.getErrorCode());
        verify(launcher, never()).launch(any(), any(), any(), any());
    }

    @Test
    void a_table_asked_for_through_its_module_is_answered_without_joining_the_project() {
        var webStudio = mock(WebStudio.class);
        var service = spy(newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                mock(TableCreatorService.class),
                mock(SummaryTableReader.class)));
        var moduleModel = mock(ProjectModel.class);
        var project = openedProject(webStudio, moduleModel, "Pricing", "Claims");
        var handle = mock(ProjectHandle.class);
        var table = mock(IOpenLTable.class);
        when(handle.project()).thenReturn(moduleModel);
        when(moduleModel.getTableById("claims-id")).thenReturn(table);
        when(table.getUri()).thenReturn("Pricing/Claims.xlsx?sheet=Rules");
        when(moduleModel.holdsTable("Pricing/Claims.xlsx?sheet=Rules")).thenReturn(true);
        when(moduleModel.getTestAndRunMethods("Pricing/Claims.xlsx?sheet=Rules"))
                .thenReturn(IOpenMethod.EMPTY_ARRAY);
        doReturn(handle).when(service).openProject(project, "Claims");

        service.getTableTests(project, "claims-id", "Claims");

        // Opening the module is what compiles it, so the table is there to be read. Joining the project's
        // compilation is what used to hold the editor's first read until every other module was built.
        verify(handle, never()).awaitCompiled();
        verify(moduleModel).getTestAndRunMethods("Pricing/Claims.xlsx?sheet=Rules");
    }

    @Test
    void a_search_narrows_by_the_header_line_and_by_the_text_written_in_the_cells(@TempDir Path dir) throws Exception {
        // Two tables on one sheet, told apart by a blank line, as a module writes them.
        var module = searchedModule(dir, "Search", new String[][]{
                {"Rules String Greeting(int hour)"},
                {"C1", "RET1"},
                {"hour < c1", "value"},
                {"int c1", "String value"},
                {"Hour", "Greeting"},
                {"12", "Good morning"},
                {null, null},
                {"Datatype Person"},
                {"String", "name"},
        });

        // The header is the line the table is written with, so a reader finds a table by its kind and signature.
        assertEquals(List.of("Person"), module.found(ProjectTableCriteriaQuery.builder().header("Datatype")));
        // The text is looked for in every cell, so a reader finds a table by what is written inside it.
        assertEquals(List.of("Greeting"), module.found(ProjectTableCriteriaQuery.builder().text("Good morning")));
        // Both narrow together, and a table that answers one but not the other is left out.
        assertEquals(List.of(), module.found(ProjectTableCriteriaQuery.builder()
                .header("Datatype")
                .text("Good morning")));
    }

    @Test
    void a_free_form_table_is_listed_only_when_it_is_asked_for(@TempDir Path dir) throws Exception {
        // A rule, and under it a note OpenL does not recognize as any kind of table.
        var module = searchedModule(dir, "Notes", new String[][]{
                {"Rules String Greeting(int hour)"},
                {"C1", "RET1"},
                {"hour < c1", "value"},
                {"int c1", "String value"},
                {"Hour", "Greeting"},
                {"12", "Good morning"},
                {null, null},
                {"Test123", "reviewed"},
                {"May", "confirmed"},
        });

        // The tree lists the rules and leaves the note out, as the Editor's tree hid its utility tables.
        assertEquals(List.of("Greeting"), module.found(ProjectTableCriteriaQuery.builder()));
        // Asked for, the note is listed among the rest, named by what its first cell says.
        assertEquals(List.of("Greeting", "Test123"), module.found(ProjectTableCriteriaQuery.builder()
                .includeOther(true)));
        // A search narrowed to a kind names what takes part, so the flag is not needed to find the note by its.
        assertEquals(List.of("Test123"), module.found(ProjectTableCriteriaQuery.builder().kinds(List.of("Other"))));
    }

    @Test
    void a_property_is_matched_as_the_value_the_table_declares_for_it(@TempDir Path dir) throws Exception {
        // A dimension property the engine keeps as a date, and one it keeps as a list of states.
        var module = searchedModule(dir, "Properties", new String[][]{
                {"Rules String Greeting(int hour)"},
                {"properties", "effectiveDate", "01/01/2009"},
                {"C1", "RET1"},
                {"hour < c1", "value"},
                {"int c1", "String value"},
                {"Hour", "Greeting"},
                {"12", "Good morning"},
        });

        // The date crosses as text and is read as the date the table declares.
        assertEquals(List.of("Greeting"), module.found(ProjectTableCriteriaQuery.builder()
                .property("effectiveDate", "2009-01-01")));
        // Another day is another value, and the table does not answer for it.
        assertEquals(List.of(), module.found(ProjectTableCriteriaQuery.builder()
                .property("effectiveDate", "2010-01-01")));
    }

    @Test
    void a_search_of_everything_compiled_waits_for_the_project_and_says_where_each_table_lives() {
        var summaryTableReader = mock(SummaryTableReader.class);
        var webStudio = mock(WebStudio.class);
        var service = spy(newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                mock(TableCreatorService.class),
                summaryTableReader));
        var projectModel = mock(ProjectModel.class);
        var job = mock(CompilationJob.class);
        var registry = mock(CompilationJobRegistry.class);
        var own = foundTable("file:/Pricing/Claims.xlsx?sheet=Main&range=A1:B2");
        var ofDependency = foundTable("file:/Common/Codes.xlsx?sheet=Main&range=A1:B2");
        var ownRow = SummaryTableView.builder().id("own").name("Bonus").build();
        var dependencyRow = SummaryTableView.builder().id("dependency").name("Codes").build();
        var project = openedProject(webStudio, projectModel, "Pricing", "Claims");
        doReturn(registry).when(service).getCompilationJobRegistry();
        when(registry.acquire(any(), any())).thenReturn(job);
        when(job.future()).thenReturn(CompletableFuture.completedFuture(null));
        when(projectModel.search(any(), eq(SearchScope.ALL))).thenReturn(List.of(own, ofDependency));
        when(summaryTableReader.read(eq(own), any())).thenReturn(ownRow);
        when(summaryTableReader.read(eq(ofDependency), any())).thenReturn(dependencyRow);
        compiledInWorkspace(webStudio, projectModel, Map.of("Pricing", "Claims", "Common", "Codes"));

        var tables = service.getTables(project,
                ProjectTableCriteriaQuery.builder().module("Claims").scope(TableSearchScope.ALL).build(),
                Pageable.unpaged());

        assertEquals(List.of(ownRow, dependencyRow), tables.getContent());
        // A table of the project searched names its module alone; one of a dependency names that project too.
        assertEquals("Claims", ownRow.module);
        assertNull(ownRow.project);
        assertNull(ownRow.projectId);
        assertEquals("Codes", dependencyRow.module);
        assertEquals("Common", dependencyRow.project);
        assertEquals(ProjectIds.of("design", "Common").value(), dependencyRow.projectId);
        // A search that reaches past one module can only be waited for: the modules it spans are compiled behind
        // the one that was opened.
        verify(job).future();
    }

    /** A table a search finds, written at the given location. */
    private static IOpenLTable foundTable(String uri) {
        var table = mock(IOpenLTable.class);
        when(table.getUri()).thenReturn(uri);
        return table;
    }

    /**
     * Compiles into the workspace one module of each given project, written in the workbook named after the module in
     * the folder named after the project, each project addressed in the design repository.
     */
    private static void compiledInWorkspace(WebStudio webStudio,
                                            ProjectModel projectModel,
                                            Map<String, String> moduleOfProject) {
        var descriptors = new ArrayList<ProjectDescriptor>();
        var loaders = new ArrayList<IDependencyLoader>();
        moduleOfProject.forEach((projectName, moduleName) -> {
            var descriptor = new ProjectDescriptor();
            descriptor.setName(projectName);
            descriptor.setProjectFolder(Path.of(projectName));
            descriptors.add(descriptor);
            var module = mock(Module.class);
            var uri = "file:/" + projectName + "/" + moduleName + ".xlsx";
            when(module.getName()).thenReturn(moduleName);
            when(module.getRulesRootPath()).thenReturn(moduleName + ".xlsx");
            when(module.getRelativeUri()).thenReturn(uri);
            when(module.getProject()).thenReturn(descriptor);
            var loader = mock(IDependencyLoader.class);
            when(loader.getModule()).thenReturn(module);
            loaders.add(loader);
            var addressed = mock(RulesProject.class);
            when(addressed.getProjectId()).thenReturn(ProjectIds.of("design", projectName));
            when(webStudio.projectOf("design", descriptor)).thenReturn(addressed);
        });
        var dependencyManager = mock(WebStudioWorkspaceRelatedDependencyManager.class);
        when(dependencyManager.getDependencyLoaders()).thenReturn(List.copyOf(loaders));
        when(webStudio.getProjects()).thenReturn(Map.of("design", descriptors));
        when(projectModel.getStudio()).thenReturn(webStudio);
        when(projectModel.getWebStudioWorkspaceDependencyManager()).thenReturn(dependencyManager);
    }

    /** A module written on disk, opened in a session whose service reads it as the editor's searches do. */
    private record SearchedModule(WorkspaceProjectService service, RulesProject project, String name) {

        /** The names of the tables of this module a query finds, in the order the answer lists them. */
        List<String> found(ProjectTableCriteriaQuery.Builder query) {
            return service.getTables(project, query.module(name).build(), Pageable.unpaged())
                    .getContent()
                    .stream()
                    .map(table -> table.name)
                    .toList();
        }
    }

    /** Writes a one-sheet module of the given rows and opens it, so a search can be run over what it holds. */
    private static SearchedModule searchedModule(Path dir, String projectName, String[][] rows) throws Exception {
        var moduleModel = TableTestProjects.projectModel(TableTestProjects.writeProject(dir, projectName, "Rules", rows));
        var webStudio = mock(WebStudio.class);
        var service = spy(newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                mock(TableCreatorService.class),
                new SummaryTableReader()));
        var registry = mock(CompilationJobRegistry.class);
        var job = mock(CompilationJob.class);
        when(registry.acquire(any(), any())).thenReturn(job);
        doReturn(registry).when(service).getCompilationJobRegistry();
        var moduleName = moduleModel.getModuleInfo().getName();
        return new SearchedModule(service, openedProject(webStudio, moduleModel, projectName, moduleName), moduleName);
    }

    @Test
    void a_table_the_named_module_does_not_hold_is_not_found() {
        var webStudio = mock(WebStudio.class);
        var service = spy(newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                mock(TableCreatorService.class),
                mock(SummaryTableReader.class)));
        var moduleModel = mock(ProjectModel.class);
        var project = openedProject(webStudio, moduleModel, "Pricing", "Claims");
        var moduleHandle = mock(ProjectHandle.class);
        var table = mock(IOpenLTable.class);
        var moduleInfo = mock(Module.class);
        when(moduleHandle.project()).thenReturn(moduleModel);
        when(moduleModel.getTableById("shared-id")).thenReturn(table);
        when(table.getUri()).thenReturn("Pricing/Shared.xlsx?sheet=Rules");
        when(moduleModel.getModuleInfo()).thenReturn(moduleInfo);
        doReturn(moduleHandle).when(service).openProject(project, "Claims");

        // Answering with a table from wherever else it lives would draw it on the wrong module's screen, and a
        // link naming the wrong module would look as if it worked.
        assertThrows(NotFoundException.class, () -> service.getTableTests(project, "shared-id", "Claims"));
        verify(moduleModel, never()).getTestAndRunMethods(any());
    }

    @Test
    void the_stack_trace_behind_a_message_is_read_only_when_a_reader_asks_for_it() {
        var webStudio = mock(WebStudio.class);
        var service = spy(newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                mock(TableCreatorService.class),
                mock(SummaryTableReader.class)));
        var moduleModel = mock(ProjectModel.class);
        var project = openedProject(webStudio, moduleModel, "Pricing", "Claims");
        var handle = mock(ProjectHandle.class);
        when(handle.project()).thenReturn(moduleModel);
        doReturn(handle).when(service).openProject(project, "Claims");
        var broken = new OpenLErrorMessage(new OpenLRuntimeException("Identifier is not found"));
        var status = ProjectCompilationStatus.newBuilder().addMessages(List.of(broken)).build();
        when(moduleModel.getCompilationStatus()).thenReturn(status);

        var trace = service.getMessageStacktrace(project, broken.getId(), "Claims");

        // The module is opened, not awaited: a trace is read off what the session has compiled already.
        assertNotNull(trace);
        assertTrue(trace.contains("Identifier is not found"));
        verify(handle, never()).awaitCompiled();
    }

    @Test
    void the_tests_covering_a_table_are_named_by_the_id_the_tables_api_addresses_them_by() {
        var moduleModel = TableTestProjects.projectModel(Path.of("test/rules/EPBDS-16463"));
        var webStudio = mock(WebStudio.class);
        var service = spy(newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                mock(TableCreatorService.class),
                mock(SummaryTableReader.class)));
        var project = openedProject(webStudio, moduleModel, "SprTests", "sprTests");
        var handle = mock(ProjectHandle.class);
        when(handle.project()).thenReturn(moduleModel);
        doReturn(handle).when(service).openProject(project, "sprTests");
        var wrapper = tableNamed(moduleModel, "Wrapper");

        var tests = service.getTableTests(project, wrapper.getId(), "sprTests");

        assertEquals(List.of("WrapperTest"), tests.stream().map(TableTestView::name).toList());
        var wrapperTest = tests.getFirst();
        // The id is the one the Tables API answers by, so the screen opens a test as it opens any other table.
        assertEquals("WrapperTest", moduleModel.getTableById(wrapperTest.id()).getName());
        assertEquals("1 test case", wrapperTest.info());
        // And it says where it is written: a test need not live in the module it exercises.
        assertEquals("sprTests", wrapperTest.module());
    }

    @Test
    void a_test_names_the_table_it_exercises_by_the_id_the_tables_api_addresses_it_by() {
        var moduleModel = TableTestProjects.projectModel(Path.of("test/rules/EPBDS-16463"));
        var webStudio = mock(WebStudio.class);
        var service = spy(newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                mock(TableCreatorService.class),
                mock(SummaryTableReader.class)));
        var project = openedProject(webStudio, moduleModel, "SprTests", "sprTests");
        var handle = mock(ProjectHandle.class);
        when(handle.project()).thenReturn(moduleModel);
        doReturn(handle).when(service).openProject(project, "sprTests");
        var wrapperTest = tableNamed(moduleModel, "WrapperTest");

        var targets = service.getTableTargets(project, wrapperTest.getId(), "sprTests");

        assertEquals(List.of("Wrapper"), targets.stream().map(TableTargetView::name).toList());
        var wrapper = targets.getFirst();
        assertEquals("Wrapper", moduleModel.getTableById(wrapper.id()).getName());
        // A table written once has no other version to be told from.
        assertNull(wrapper.dimensions());
        // And where it is written, because a test need not live in the module it exercises.
        assertEquals("sprTests", wrapper.module());
    }

    @Test
    void a_table_that_is_no_test_exercises_nothing() {
        var moduleModel = TableTestProjects.projectModel(Path.of("test/rules/EPBDS-16463"));
        var webStudio = mock(WebStudio.class);
        var service = spy(newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                mock(TableCreatorService.class),
                mock(SummaryTableReader.class)));
        var project = openedProject(webStudio, moduleModel, "SprTests", "sprTests");
        var handle = mock(ProjectHandle.class);
        when(handle.project()).thenReturn(moduleModel);
        doReturn(handle).when(service).openProject(project, "sprTests");
        var wrapper = tableNamed(moduleModel, "Wrapper");

        assertTrue(service.getTableTargets(project, wrapper.getId(), "sprTests").isEmpty());
    }

    /** The compiled table of the module carrying the given name. */
    private static IOpenLTable tableNamed(ProjectModel model, String name) {
        return model.getAllTableSyntaxNodes()
                .stream()
                .map(TableSyntaxNodeAdapter::new)
                .filter(table -> name.equals(table.getName()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("no table named " + name));
    }

    @Test
    void stopping_a_compilation_tells_the_module_the_session_has_open() {
        var webStudio = mock(WebStudio.class);
        var service = newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                mock(TableCreatorService.class),
                mock(SummaryTableReader.class));
        var moduleModel = mock(ProjectModel.class);
        var project = openedProject(webStudio, moduleModel, "Pricing", "Claims");
        var open = new Module();
        open.setName("Claims");
        when(webStudio.getCurrentModule()).thenReturn(open);

        service.cancelModuleCompilation(project, "Claims");

        verify(moduleModel).cancelCompilation();
    }

    @Test
    void stopping_a_compilation_of_a_module_left_behind_stops_nothing() {
        var webStudio = mock(WebStudio.class);
        var service = newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                mock(TableCreatorService.class),
                mock(SummaryTableReader.class));
        var moduleModel = mock(ProjectModel.class);
        var project = openedProject(webStudio, moduleModel, "Pricing", "Claims");
        var open = new Module();
        open.setName("Pricing");
        when(webStudio.getCurrentModule()).thenReturn(open);

        service.cancelModuleCompilation(project, "Claims");

        // One that has not begun yet is dropped.
        verify(webStudio).cancelLaunched(project.getProjectId(), "Claims");
        // What the session compiles now is what the module it moved to asked for, and that stays.
        verify(moduleModel, never()).cancelCompilation();
    }

    @Test
    void stopping_a_compilation_of_a_module_named_alike_in_another_project_stops_nothing() {
        var webStudio = mock(WebStudio.class);
        var service = newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                mock(TableCreatorService.class),
                mock(SummaryTableReader.class));
        var moduleModel = mock(ProjectModel.class);
        var open = openedProject(webStudio, moduleModel, "Pricing", "Main");
        when(open.getProjectId()).thenReturn(ProjectId.of("PRICING"));
        var openModule = new Module();
        openModule.setName("Main");
        when(webStudio.getCurrentModule()).thenReturn(openModule);
        var asked = mock(RulesProject.class);
        when(asked.getProjectId()).thenReturn(ProjectId.of("CLAIMS"));
        when(asked.getBranch()).thenReturn("main");

        service.cancelModuleCompilation(asked, "Main");

        // The session compiles the module of the project it has open, which nobody asked to stop.
        verify(moduleModel, never()).cancelCompilation();
    }

    /** A service that hands the module compiles it is asked for to the given launcher. */
    private static WorkspaceProjectService serviceCompilingWith(WebStudio webStudio,
                                                                ModuleCompilationLauncher launcher) {
        return newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                mock(UserWorkspace.class),
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                mock(TableCreatorService.class),
                mock(SummaryTableReader.class),
                mock(ApplicationEventPublisher.class),
                mock(MultiUserWorkspaceManager.class),
                mock(TableCopyService.class),
                mock(TablePropertiesService.class),
                launcher,
                mock(UploadFormatting.class));
    }

    /** A service that formats the uploads into an opened project with the given formatting. */
    private static WorkspaceProjectService serviceFormattingUploads(WebStudio webStudio, UploadFormatting uploads) {
        return newService(
                mock(RepositoryAclService.class),
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                mock(TableCreatorService.class),
                mock(SummaryTableReader.class),
                mock(ApplicationEventPublisher.class),
                mock(MultiUserWorkspaceManager.class),
                mock(TableCopyService.class),
                mock(TablePropertiesService.class),
                mock(ModuleCompilationLauncher.class),
                uploads);
    }

    /**
     * An opened project the session answers for, declaring the named modules. The model it opens into is the one
     * given, so a test can say what its search finds.
     */
    private static RulesProject openedProject(WebStudio webStudio,
                                              ProjectModel projectModel,
                                              String projectName,
                                              String... moduleNames) {
        var project = mock(RulesProject.class);
        var repository = mock(BranchRepository.class);
        when(repository.getId()).thenReturn("design");
        when(project.getRepository()).thenReturn(repository);
        when(project.getName()).thenReturn(projectName);
        when(project.getBranch()).thenReturn("main");
        when(project.isOpened()).thenReturn(true);

        var descriptor = new ProjectDescriptor();
        descriptor.setName(projectName);
        descriptor.setModules(Arrays.stream(moduleNames).map(name -> {
            var module = new Module();
            module.setProject(descriptor);
            module.setName(name);
            return module;
        }).collect(Collectors.toCollection(ArrayList::new)));
        when(webStudio.getProjectByName("design", projectName)).thenReturn(descriptor);
        when(webStudio.getModel()).thenReturn(projectModel);
        when(webStudio.getCurrentProject()).thenReturn(project);
        return project;
    }

    /** A syntax node the table selector can read a Datatype header from. */
    private static TableSyntaxNode datatypeNode(String header) {
        var node = mock(TableSyntaxNode.class);
        var headerNode = mock(HeaderSyntaxNode.class);
        when(node.getType()).thenReturn(XlsNodeTypes.XLS_DATATYPE.toString());
        when(node.getHeader()).thenReturn(headerNode);
        when(headerNode.getSourceString()).thenReturn(header);
        return node;
    }

    @Test
    void has_missing_data_is_false_only_when_every_filled_field_is_present() {
        assertFalse(WorkspaceProjectService.hasMissingData(completeDescriptor()));

        var noComment = completeDescriptor();
        noComment.setComment(null);
        assertTrue(WorkspaceProjectService.hasMissingData(noComment));

        var noModules = completeDescriptor();
        noModules.setModules(new ArrayList<>());
        assertTrue(WorkspaceProjectService.hasMissingData(noModules));

        var noPatterns = completeDescriptor();
        noPatterns.setPropertiesFileNamePatterns(new String[0]);
        assertTrue(WorkspaceProjectService.hasMissingData(noPatterns));

        var noExposedMethods = completeDescriptor();
        noExposedMethods.setExposedMethods(null);
        assertTrue(WorkspaceProjectService.hasMissingData(noExposedMethods));
    }

    private static ProjectDescriptor completeDescriptor() {
        var descriptor = new ProjectDescriptor();
        descriptor.setComment("comment");
        var module = new Module();
        module.setName("Pricing");
        module.setRulesRootPath("rules/Pricing.xlsx");
        descriptor.setModules(new ArrayList<>(List.of(module)));
        descriptor.setPropertiesFileNamePatterns(new String[]{"%lob%"});
        descriptor.setExposedMethods(new ExposedMethods());
        return descriptor;
    }

    private static WorkspaceProjectService newService(RepositoryAclService acl,
                                                      ProtectedBranchBypassService bypassService) {
        return newService(acl, bypassService, null);
    }

    private static WorkspaceProjectService newService(RepositoryAclService acl,
                                                      ProtectedBranchBypassService bypassService,
                                                      UserWorkspace userWorkspace) {
        return newService(acl, bypassService, userWorkspace, mock(ProjectStateValidator.class), mock(WebStudio.class));
    }

    private static WorkspaceProjectService newService(RepositoryAclService acl,
                                                      ProtectedBranchBypassService bypassService,
                                                      UserWorkspace userWorkspace,
                                                      ProjectStateValidator projectStateValidator,
                                                      WebStudio webStudio) {
        return newService(acl, bypassService, userWorkspace, projectStateValidator, webStudio,
                mock(AclProjectsHelper.class));
    }

    private static WorkspaceProjectService newService(RepositoryAclService acl,
                                                      ProtectedBranchBypassService bypassService,
                                                      UserWorkspace userWorkspace,
                                                      ProjectStateValidator projectStateValidator,
                                                      WebStudio webStudio,
                                                      AclProjectsHelper aclProjectsHelper) {
        return newService(
                acl,
                bypassService,
                userWorkspace,
                projectStateValidator,
                webStudio,
                aclProjectsHelper,
                mock(TableCreatorService.class));
    }

    private static WorkspaceProjectService newService(RepositoryAclService acl,
                                                      ProtectedBranchBypassService bypassService,
                                                      UserWorkspace userWorkspace,
                                                      ProjectStateValidator projectStateValidator,
                                                      WebStudio webStudio,
                                                      AclProjectsHelper aclProjectsHelper,
                                                      ApplicationEventPublisher eventPublisher) {
        return newService(
                acl,
                bypassService,
                userWorkspace,
                projectStateValidator,
                webStudio,
                aclProjectsHelper,
                mock(TableCreatorService.class),
                mock(SummaryTableReader.class),
                eventPublisher);
    }

    private static WorkspaceProjectService newService(RepositoryAclService acl,
                                                      ProtectedBranchBypassService bypassService,
                                                      UserWorkspace userWorkspace,
                                                      ProjectStateValidator projectStateValidator,
                                                      WebStudio webStudio,
                                                      AclProjectsHelper aclProjectsHelper,
                                                      TableCreatorService tableCreatorService) {
        return newService(
                acl,
                bypassService,
                userWorkspace,
                projectStateValidator,
                webStudio,
                aclProjectsHelper,
                tableCreatorService,
                mock(SummaryTableReader.class),
                mock(ApplicationEventPublisher.class));
    }

    private static WorkspaceProjectService newService(RepositoryAclService acl,
                                                      ProtectedBranchBypassService bypassService,
                                                      UserWorkspace userWorkspace,
                                                      ProjectStateValidator projectStateValidator,
                                                      WebStudio webStudio,
                                                      AclProjectsHelper aclProjectsHelper,
                                                      TableCreatorService tableCreatorService,
                                                      SummaryTableReader summaryTableReader) {
        return newService(
                acl,
                bypassService,
                userWorkspace,
                projectStateValidator,
                webStudio,
                aclProjectsHelper,
                tableCreatorService,
                summaryTableReader,
                mock(ApplicationEventPublisher.class));
    }

    private static WorkspaceProjectService newService(RepositoryAclService acl,
                                                      ProtectedBranchBypassService bypassService,
                                                      UserWorkspace userWorkspace,
                                                      ProjectStateValidator projectStateValidator,
                                                      WebStudio webStudio,
                                                      AclProjectsHelper aclProjectsHelper,
                                                      TableCreatorService tableCreatorService,
                                                      SummaryTableReader summaryTableReader,
                                                      ApplicationEventPublisher eventPublisher) {
        return newService(
                acl,
                bypassService,
                userWorkspace,
                projectStateValidator,
                webStudio,
                aclProjectsHelper,
                tableCreatorService,
                summaryTableReader,
                eventPublisher,
                mock(MultiUserWorkspaceManager.class));
    }

    private static WorkspaceProjectService newService(RepositoryAclService acl,
                                                      ProtectedBranchBypassService bypassService,
                                                      UserWorkspace userWorkspace,
                                                      ProjectStateValidator projectStateValidator,
                                                      WebStudio webStudio,
                                                      AclProjectsHelper aclProjectsHelper,
                                                      TableCreatorService tableCreatorService,
                                                      SummaryTableReader summaryTableReader,
                                                      ApplicationEventPublisher eventPublisher,
                                                      MultiUserWorkspaceManager workspaceManager,
                                                      TableCopyService tableCopyService,
                                                      TablePropertiesService tablePropertiesService) {
        return newService(acl, bypassService, userWorkspace, projectStateValidator, webStudio, aclProjectsHelper,
                tableCreatorService, summaryTableReader, eventPublisher, workspaceManager, tableCopyService,
                tablePropertiesService, mock(ModuleCompilationLauncher.class), mock(UploadFormatting.class));
    }

    private static WorkspaceProjectService newService(RepositoryAclService acl,
                                                      ProtectedBranchBypassService bypassService,
                                                      UserWorkspace userWorkspace,
                                                      ProjectStateValidator projectStateValidator,
                                                      WebStudio webStudio,
                                                      AclProjectsHelper aclProjectsHelper,
                                                      TableCreatorService tableCreatorService,
                                                      SummaryTableReader summaryTableReader,
                                                      ApplicationEventPublisher eventPublisher,
                                                      MultiUserWorkspaceManager workspaceManager,
                                                      TableCopyService tableCopyService,
                                                      TablePropertiesService tablePropertiesService,
                                                      ModuleCompilationLauncher moduleCompilationLauncher,
                                                      UploadFormatting uploadFormatting) {
        var dependencyResolver = mock(ProjectDependencyResolver.class);
        when(dependencyResolver.getProjectDependencies(any(RulesProject.class))).thenReturn(List.of());
        doReturn(List.of()).when(dependencyResolver).getDependsOnProject(any(RulesProject.class));
        // Writes run through the session's queue, so the studio a test is given has a real one: stubbed away,
        // it would answer a write without running it.
        when(webStudio.getWorkbookWrites()).thenReturn(new WorkbookWrites());
        // The work in the background runs in a turn of its own
        OpenedProjectServices.runInTurn(webStudio);

        return new WorkspaceProjectService(
                acl,
                projectStateValidator,
                dependencyResolver,
                summaryTableReader,
                mock(RawTableReader.class),
                mock(TableEditorsReader.class),
                List.of(),
                repository -> mock(NewBranchValidator.class),
                mock(BeanValidationProvider.class),
                tableCreatorService,
                tableCopyService,
                tablePropertiesService,
                mock(TableRunStateService.class),
                mock(TableDetailsService.class),
                new TableVersionService(),
                mock(ProjectMetadataService.class),
                mock(TableWriterExecutor.class),
                mock(TableWritersFactory.class),
                mock(SystemPropertiesService.class),
                eventPublisher,
                new ProjectAuditor(eventPublisher),
                bypassService,
                mock(DetailedMessageDescriptionMapper.class),
                mock(LocalWorkspaceManager.class),
                workspaceManager,
                aclProjectsHelper,
                mock(ProjectAccessService.class),
                mock(ProjectStatusMapper.class),
                environment(),
                new ProjectTagsCache(mock(CacheManager.class)),
                new ProjectListingContext(),
                OpenedProjectServices.of(webStudio),
                moduleCompilationLauncher,
                () -> userWorkspace, uploadFormatting, mock(MarkdownTableFiles.class)) {

            private final ProjectsMergeLauncher mergeLauncher = mock(ProjectsMergeLauncher.class);

            @Override
            public WebStudio getWebStudio() {
                return webStudio;
            }

            @Override
            protected ProjectsMergeLauncher getMergeLauncher() {
                return mergeLauncher;
            }
        };
    }

    private static WorkspaceProjectService newService(RepositoryAclService acl,
                                                      ProtectedBranchBypassService bypassService,
                                                      UserWorkspace userWorkspace,
                                                      ProjectStateValidator projectStateValidator,
                                                      WebStudio webStudio,
                                                      AclProjectsHelper aclProjectsHelper,
                                                      TableCreatorService tableCreatorService,
                                                      SummaryTableReader summaryTableReader,
                                                      ApplicationEventPublisher eventPublisher,
                                                      MultiUserWorkspaceManager workspaceManager) {
        return newService(
                acl,
                bypassService,
                userWorkspace,
                projectStateValidator,
                webStudio,
                aclProjectsHelper,
                tableCreatorService,
                summaryTableReader,
                eventPublisher,
                workspaceManager,
                mock(TableCopyService.class),
                mock(TablePropertiesService.class));
    }

    private static WorkspaceProjectService newCopyService(RepositoryAclService acl,
                                                          WebStudio webStudio,
                                                          TableCreatorService tableCreatorService,
                                                          TableCopyService tableCopyService,
                                                          SummaryTableReader summaryTableReader,
                                                          TablePropertiesService tablePropertiesService) {
        return newService(
                acl,
                mock(ProtectedBranchBypassService.class),
                null,
                mock(ProjectStateValidator.class),
                webStudio,
                mock(AclProjectsHelper.class),
                tableCreatorService,
                summaryTableReader,
                mock(ApplicationEventPublisher.class),
                mock(MultiUserWorkspaceManager.class),
                tableCopyService,
                tablePropertiesService);
    }

    private static WorkspaceProjectService newDeleteService(RepositoryAclService acl,
                                                            UserWorkspace userWorkspace,
                                                            ProjectStateValidator projectStateValidator,
                                                            WebStudio webStudio,
                                                            AclProjectsHelper aclProjectsHelper,
                                                            MultiUserWorkspaceManager workspaceManager) {
        return newService(
                acl,
                mock(ProtectedBranchBypassService.class),
                userWorkspace,
                projectStateValidator,
                webStudio,
                aclProjectsHelper,
                mock(TableCreatorService.class),
                mock(SummaryTableReader.class),
                mock(ApplicationEventPublisher.class),
                workspaceManager);
    }

    private static RawTableView rawTable(String name) {
        return RawTableView.builder()
                .kind(TableKind.RULES)
                .name(name)
                .source(List.of())
                .build();
    }

    private static Environment environment() {
        var environment = mock(Environment.class);
        Props.setEnvironment(environment);
        return environment;
    }

    private static Environment commentValidationEnvironment() {
        var environment = mock(Environment.class);
        when(environment.getProperty("repository.design.comment-template.comment-validation-pattern"))
                .thenReturn("MATCH-.+");
        when(environment.getProperty("repository.design.comment-template.invalid-comment-message"))
                .thenReturn("Invalid generated comment");
        return environment;
    }

    private RulesProject projectWithSimpleExcelModule() throws Exception {
        var projectFolder = tempDir.resolve("PricingProject");
        Files.createDirectories(projectFolder);
        Files.createFile(projectFolder.resolve("Pricing.xlsx"));

        var repository = repository();
        return project(repository, "PricingProject", "PricingProject");
    }

    private RulesProject project(Repository repository, String name, String folderPath) {
        var project = mock(RulesProject.class);
        fillProject(project, repository, name, folderPath);
        return project;
    }

    private RulesProject closedProject(String descriptor, String... files) throws Exception {
        var repositoryRoot = tempDir.resolve("design-repository-" + System.nanoTime());
        Files.createDirectories(repositoryRoot);
        var repository = new FileSystemRepository();
        repository.setRoot(repositoryRoot);
        repository.setId("design");
        repository.setName("Design");

        var projectName = "ClosedProject";
        var projectFolder = repositoryRoot.resolve(projectName);
        Files.createDirectories(projectFolder);
        Files.writeString(projectFolder.resolve("rules.xml"), descriptor);
        for (var file : files) {
            var path = projectFolder.resolve(file);
            var parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.createFile(path);
        }

        var user = mock(WorkspaceUser.class);
        when(user.getUserName()).thenReturn("user");
        var localRepoRoot = tempDir.resolve("local-repository-" + System.nanoTime());
        var localRepository = new LocalRepository(localRepoRoot, MetainfoRegistry.open(localRepoRoot));
        var designFileData = repository.check(projectName);
        var project = new RulesProject(user, localRepository, null, repository, designFileData, mock(LockEngine.class));
        project.setFileData(designFileData);
        return project;
    }

    private RulesProject savableProjectOnBranch(RepositoryAclService acl, ProjectStateValidator projectStateValidator) {
        var repository = mock(BranchRepository.class);
        when(repository.getId()).thenReturn("design");
        when(repository.getName()).thenReturn("Design");
        when(repository.supports()).thenReturn(new FeaturesBuilder(repository).setBranches(true).build());
        var project = mock(RulesProject.class);
        fillProject(project, repository, "PricingProject", "PricingProject");
        var fileData = mock(FileData.class);
        when(project.isModified()).thenReturn(true);
        when(project.getFileData()).thenReturn(fileData);
        when(project.isSupportsBranches()).thenReturn(true);
        when(project.getBranch()).thenReturn("feature/rates");
        when(projectStateValidator.canSave(project)).thenReturn(true);
        when(acl.isGranted(project, List.of(BasePermission.WRITE))).thenReturn(true);
        return project;
    }

    private static UserWorkspace workspaceWith(DesignTimeRepository designTimeRepository) {
        var userWorkspace = mock(UserWorkspace.class);
        var user = mock(WorkspaceUser.class);
        when(userWorkspace.getUser()).thenReturn(user);
        when(user.getUserName()).thenReturn("jane");
        when(userWorkspace.getDesignTimeRepository()).thenReturn(designTimeRepository);
        return userWorkspace;
    }

    private void fillProject(RulesProject project, Repository repository, String name, String folderPath) {
        when(project.getRepository()).thenReturn(repository);
        when(project.getDesignRepository()).thenReturn(repository);
        when(project.getBusinessName()).thenReturn(name);
        when(project.getName()).thenReturn(name);
        when(project.getDesignProjectName()).thenReturn(name);
        when(project.getDesignFolderName()).thenReturn(folderPath);
        when(project.getFolderPath()).thenReturn(folderPath);
        when(project.getLocalTags()).thenReturn(Map.of());
        // The descriptor right in the folder makes it a project.
        var descriptor = mock(AProjectResource.class);
        when(descriptor.getInternalPath()).thenReturn("rules.xml");
        when(project.filesUnder()).thenReturn(List.of(descriptor));
    }

    private static Repository repository() {
        var repository = mock(Repository.class);
        when(repository.getId()).thenReturn("design");
        when(repository.getName()).thenReturn("Design");
        when(repository.supports()).thenReturn(new FeaturesBuilder(repository).build());
        return repository;
    }

    private UserWorkspace workspaceFor(RulesProject... projects) {
        var localRepository = mock(LocalRepository.class);
        when(localRepository.getRoot()).thenReturn(tempDir);

        var localWorkspace = mock(LocalWorkspace.class);
        when(localWorkspace.getRepository("design")).thenReturn(localRepository);
        for (var project : projects) {
            when(project.getLocalRepository()).thenReturn(localRepository);
        }

        var userWorkspace = mock(UserWorkspace.class);
        when(userWorkspace.getLocalWorkspace()).thenReturn(localWorkspace);
        when(userWorkspace.getProjects()).thenReturn(List.of(projects));
        var designTimeRepository = mock(DesignTimeRepository.class);
        when(userWorkspace.getDesignTimeRepository()).thenReturn(designTimeRepository);
        return userWorkspace;
    }

    private static void mockMembership(UserWorkspace workspace, RulesProject project, String... branches) {
        var entries = new LinkedHashMap<String, BranchedProject.BranchEntry>();
        for (String branch : branches) {
            entries.put(branch, mock(BranchedProject.BranchEntry.class));
        }
        var branchedProject = mock(BranchedProject.class);
        when(branchedProject.entries()).thenReturn(entries);
        when(workspace.getDesignTimeRepository()
                .getBranchedProject(project.getDesignRepository().getId(), project.getDesignProjectName()))
                .thenReturn(Optional.of(branchedProject));
    }

    private UserWorkspace userWorkspaceWithNonDirectoryParent() throws Exception {
        var workspacesRoot = tempDir.resolve("workspaces-parent-file");
        Files.writeString(workspacesRoot, "not a directory");
        var localWorkspace = mock(LocalWorkspace.class);
        when(localWorkspace.getLocation()).thenReturn(workspacesRoot.resolve("user").toFile());

        var userWorkspace = mock(UserWorkspace.class);
        when(userWorkspace.getLocalWorkspace()).thenReturn(localWorkspace);
        var designTimeRepository = mock(DesignTimeRepository.class);
        when(userWorkspace.getDesignTimeRepository()).thenReturn(designTimeRepository);
        return userWorkspace;
    }

}
