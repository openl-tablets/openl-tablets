package org.openl.studio.repositories.rest.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import jakarta.validation.Valid;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.security.acls.domain.BasePermission;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.multipart.MultipartFile;

import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.ProjectStatus;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.FeaturesBuilder;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.rest.acl.service.AclProjectsHelper;
import org.openl.rules.workspace.ProjectId;
import org.openl.rules.workspace.ProjectIds;
import org.openl.security.acl.repository.RepositoryAclService;
import org.openl.studio.audit.model.AuditAction;
import org.openl.studio.audit.model.AuditEvent;
import org.openl.studio.audit.service.ProjectAuditor;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.ForbiddenException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.common.validation.BeanValidationProvider;
import org.openl.studio.projects.converter.ProjectIdConverter;
import org.openl.studio.projects.model.ProjectViewModel;
import org.openl.studio.projects.service.protection.ProtectedBranchBypassService;
import org.openl.studio.repositories.model.CreateFromProjectModel;
import org.openl.studio.repositories.model.CreateUpdateProjectModel;
import org.openl.studio.repositories.model.RepositoryConfigModel;
import org.openl.studio.repositories.service.DesignTimeRepositoryService;
import org.openl.studio.repositories.service.ProjectCreationLock;
import org.openl.studio.repositories.service.ProjectCreationService;
import org.openl.studio.repositories.service.ProjectCreationTargetResolver;
import org.openl.studio.repositories.service.RepositoryConfigService;
import org.openl.studio.repositories.service.ZipProjectSaveStrategy;
import org.openl.studio.repositories.validator.CreateUpdateProjectModelValidator;
import org.openl.studio.repositories.validator.ZipArchiveValidator;

class DesignTimeRepositoryControllerTest {

    private final List<AuditEvent> events = new ArrayList<>();

    private static final String REPOSITORY_ID = "design";
    private static final String BRANCH = "main";

    private ProjectCreationLock projectCreationLock;
    private ProjectCreationLock.Held repositoryLock;
    private ProjectCreationLock.Held projectLock;
    private BranchRepository repository;
    private RepositoryAclService designRepositoryAclService;
    private BeanValidationProvider validationProvider;
    private ZipProjectSaveStrategy zipProjectSaveStrategy;
    private AclProjectsHelper aclProjectsHelper;
    private ProtectedBranchBypassService bypassService;
    private ProjectCreationService projectCreationService;
    private ProjectCreationTargetResolver projectCreationTargetResolver;
    private RepositoryConfigService repositoryConfigService;
    private ProjectIdConverter projectIdConverter;
    private CreateUpdateProjectModelValidator createUpdateProjectModelValidator;
    private DesignTimeRepositoryController controller;
    private @Nullable String path;
    private boolean overwrite;

    @BeforeEach
    void setUp() {
        repository = mock(BranchRepository.class);
        designRepositoryAclService = mock(RepositoryAclService.class);
        validationProvider = mock(BeanValidationProvider.class);
        zipProjectSaveStrategy = mock(ZipProjectSaveStrategy.class);
        repositoryConfigService = mock(RepositoryConfigService.class);
        projectIdConverter = mock(ProjectIdConverter.class);
        aclProjectsHelper = mock(AclProjectsHelper.class);
        bypassService = mock(ProtectedBranchBypassService.class);
        projectCreationService = mock(ProjectCreationService.class);
        projectCreationTargetResolver = mock(ProjectCreationTargetResolver.class);
        createUpdateProjectModelValidator = mock(CreateUpdateProjectModelValidator.class);

        projectCreationLock = mock(ProjectCreationLock.class);
        repositoryLock = mock(ProjectCreationLock.Held.class);
        projectLock = mock(ProjectCreationLock.Held.class);

        when(projectCreationLock.acquire(REPOSITORY_ID)).thenReturn(repositoryLock);
        when(projectCreationLock.acquireProject(eq(REPOSITORY_ID), nullable(String.class))).thenReturn(projectLock);
        when(repository.getId()).thenReturn(REPOSITORY_ID);
        when(repository.getBranch()).thenReturn(BRANCH);
        when(repository.supports()).thenReturn(new FeaturesBuilder(repository).build());
        when(aclProjectsHelper.hasCreateProjectPermission(REPOSITORY_ID)).thenReturn(true);
        when(projectCreationTargetResolver.resolve(eq(repository), nullable(String.class))).thenReturn(repository);
        when(projectCreationTargetResolver.resolve(eq(repository), nullable(String.class), any(Boolean.class)))
                .thenReturn(repository);

        controller = new DesignTimeRepositoryController(
                designRepositoryAclService,
                validationProvider,
                createUpdateProjectModelValidator,
                mock(ZipArchiveValidator.class),
                zipProjectSaveStrategy,
                projectCreationLock,
                aclProjectsHelper,
                mock(DesignTimeRepositoryService.class),
                bypassService,
                projectCreationService,
                projectCreationTargetResolver,
                repositoryConfigService,
                projectIdConverter,
                new ProjectAuditor(event -> events.add((AuditEvent) event)));

        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("user", "password"));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void configOfTheRepositoryIsReadForTheCreateForms() {
        var config = new RepositoryConfigModel(null,
                new RepositoryConfigModel.Comment("EPBDS-\\d+.*", "Start the comment with a ticket"));
        when(repositoryConfigService.getConfig(REPOSITORY_ID)).thenReturn(config);

        assertEquals(config, controller.getConfig(repository));
    }

    @Test
    void createProjectFromProjectRequiresBranchProtectionBypass() throws IOException {
        var source = sourceProject("Source");
        when(projectCreationService.copyProject(repository, "Copy", null, source, "comment", "rev-1"))
                .thenReturn(created("Copy"));

        controller.createProjectFromProject(repository, "Copy",
                new CreateFromProjectModel(sourceId("Source"), null, "comment", "rev-1"));

        verify(bypassService).requireBypassOrThrow(repository, BRANCH, REPOSITORY_ID, false);
    }

    @Test
    void aCopyOnAProtectedBranchRecordsTheBypassOnceItIsMade() throws IOException {
        var source = sourceProject("Source");
        when(repository.isBranchProtected(BRANCH)).thenReturn(true);
        when(projectCreationService.copyProject(repository, "Copy", null, source, "comment", null))
                .thenReturn(created("Copy"));

        controller.createProjectFromProject(repository, "Copy",
                new CreateFromProjectModel(sourceId("Source"), null, "comment", null));

        var bypass = events.getFirst();
        assertEquals(AuditAction.PROTECTION_BYPASSED, bypass.action());
        assertEquals(REPOSITORY_ID, bypass.target());
        assertEquals(Map.of("branch", BRANCH, "project", "Copy"), bypass.details());
    }

    @Test
    void aCopyThatFailedOnAProtectedBranchRecordsNoBypass() {
        var source = sourceProject("Source");
        when(repository.isBranchProtected(BRANCH)).thenReturn(true);
        when(projectCreationService.copyProject(repository, "Copy", null, source, "comment", null))
                .thenThrow(new ConflictException("project.exists.message"));
        var model = new CreateFromProjectModel(sourceId("Source"), null, "comment", null);

        assertThrows(ConflictException.class, () -> controller.createProjectFromProject(repository, "Copy", model));

        assertTrue(events.isEmpty());
    }

    @Test
    void aBranchTheResolutionSpellsOtherwiseIsCheckedAsItResolves() throws IOException {
        var source = sourceProject("Source");
        when(repository.supports()).thenReturn(new FeaturesBuilder(repository).setBranches(true).build());
        var resolved = mock(BranchRepository.class);
        when(resolved.getId()).thenReturn(REPOSITORY_ID);
        when(resolved.getBranch()).thenReturn(BRANCH);
        when(resolved.supports()).thenReturn(new FeaturesBuilder(resolved).setBranches(true).build());
        when(projectCreationTargetResolver.resolve(repository, "MAIN")).thenReturn(resolved);
        when(projectCreationService.copyProject(resolved, "Copy", null, source, "comment", null))
                .thenReturn(created("Copy"));

        controller.createProjectFromProject(repository, "Copy",
                new CreateFromProjectModel(sourceId("Source"), null, "comment", null, "MAIN"));

        verify(bypassService).requireBypassOrThrow(repository, "MAIN", REPOSITORY_ID, false);
        verify(bypassService).requireBypassOrThrow(resolved, BRANCH, REPOSITORY_ID, false);
    }

    @Test
    void anOmittedCommentNamesTheProjectThatIsActuallyCopied() throws IOException {
        // The request addresses its source by an id, which is no name to put in a commit comment.
        var source = sourceProject("Source");
        when(source.getBusinessName()).thenReturn("Source Rules");
        when(projectCreationService.copyProject(repository, "Copy", null, source, "Copied from: Source Rules.", null))
                .thenReturn(created("Copy"));

        controller.createProjectFromProject(repository, "Copy",
                new CreateFromProjectModel(sourceId("Source"), null, null, null));

        verify(projectCreationService).copyProject(repository, "Copy", null, source, "Copied from: Source Rules.", null);
    }

    @Test
    void projectCopyUsesTheResolvedTargetBranch() throws IOException {
        var target = mock(BranchRepository.class);
        var data = created("Copy");
        when(target.getId()).thenReturn(REPOSITORY_ID);
        when(target.supports()).thenReturn(new FeaturesBuilder(target).setBranches(true).build());
        when(projectCreationTargetResolver.resolve(repository, "feature/rates")).thenReturn(target);
        var source = sourceProject("Source");
        when(projectCreationService.copyProject(target, "Copy", null, source, "comment", null)).thenReturn(data);

        controller.createProjectFromProject(repository, "Copy",
                new CreateFromProjectModel(sourceId("Source"), null, "comment", null, "feature/rates"));

        verify(projectCreationTargetResolver).resolve(repository, "feature/rates");
        verify(projectCreationService).copyProject(target, "Copy", null, source, "comment", null);
    }

    @Test
    void copyChecksBranchProtectionBeforeResolvingTheTarget() {
        rejectRequestedBranch("protected/new");
        sourceProject("Source");
        var request = new CreateFromProjectModel(sourceId("Source"), null, "comment", null, "protected/new");

        assertThrows(ConflictException.class,
                () -> controller.createProjectFromProject(repository, "Copy", request));

        verify(projectCreationTargetResolver, never()).resolve(repository, "protected/new");
        verify(projectCreationService, never()).copyProject(any(Repository.class), any(), any(),
                any(RulesProject.class), any(), any());
    }

    @Test
    void createChecksBranchProtectionBeforeResolvingTheTarget() {
        rejectRequestedBranch("protected/new");

        assertThrows(ConflictException.class,
                () -> controller.createProject(repository,
                        "Project",
                        null,
                        "comment",
                        null,
                        "predefined",
                        "templates",
                        "Sample Project",
                        "Models",
                        "rules/Models.xlsx",
                        "Algorithms",
                        "rules/Algorithms.xlsx",
                        false,
                        null,
                        "protected/new",
                        false));

        verifyNoInteractions(projectCreationTargetResolver);
        verify(projectCreationService, never()).createFromTemplate(any(Repository.class), any(), any(), any(), any(),
                any(), any(), any());
    }

    @Test
    void createProjectFromArchiveRegistersTagsFromDesignProject() throws Exception {
        when(aclProjectsHelper.hasCreateProjectPermission(REPOSITORY_ID)).thenReturn(true);
        var archive = mock(MultipartFile.class);
        when(archive.getOriginalFilename()).thenReturn("Project.zip");
        when(archive.getInputStream()).thenReturn(InputStream.nullInputStream());
        var data = new FileData();
        data.setName("Project");
        when(zipProjectSaveStrategy.save(eq(repository), any(CreateUpdateProjectModel.class), any(Path.class)))
                .thenReturn(data);
        when(zipProjectSaveStrategy.folderOf(eq(repository), any(CreateUpdateProjectModel.class)))
                .thenReturn("DESIGN/rules/Project");
        var folderAcl = new ProjectCreationService.FolderAcl(true, Map.of());
        when(projectCreationService.folderAcl(repository, "DESIGN/rules/Project")).thenReturn(folderAcl);

        controller.createProject(repository, "Project", null, "comment", List.of(archive), null, null, null,
                "Models", "rules/Models.xlsx", "Algorithms", "rules/Algorithms.xlsx", false, null, null, false);

        // The access list is weighed before the archive is written: the write publishes the project to the index.
        var written = inOrder(projectCreationService, zipProjectSaveStrategy);
        written.verify(projectCreationService).folderAcl(repository, "DESIGN/rules/Project");
        written.verify(zipProjectSaveStrategy).save(eq(repository), any(CreateUpdateProjectModel.class),
                any(Path.class));
        var order = inOrder(projectCreationService);
        order.verify(projectCreationService).finishArchiveUpload(any(AProject.class), eq(false), eq(folderAcl));
        order.verify(projectCreationService).registerExtensibleTags(any(AProject.class));
        order.verify(projectCreationService).awaitProjectVisibility(repository);
        order.verify(projectCreationService).refreshWorkspaceAfterDesignChange();
        verify(projectCreationService).applyStatusAfterCreate(repository, "Project", null);
    }

    @Test
    void contentCreationKeepsItsOpenedDefaultAndUsesTheIndexedProjectName() throws Exception {
        var data = new FileData();
        data.setName("Project:hash");
        when(projectCreationService.createFromTemplate(repository, "Project", null,
                "predefined", "templates", "Sample Project", "comment", null)).thenReturn(data);

        var id = idOfWritten(repository, data);

        var created = controller.createProject(repository, "Project", null, "comment", null, "predefined",
                "templates", "Sample Project", "Models", "rules/Models.xlsx", "Algorithms", "rules/Algorithms.xlsx",
                false, null, null, false);

        verify(projectCreationService).applyStatusAfterCreate(repository, "Project:hash", ProjectStatus.VIEWING);
        // The answer names the project by the id of the folder written, which the project list reports for it.
        assertEquals(id, created.id);
    }

    @Test
    void copyAnswersTheIdOfTheCopyWithTheBranchAndTheRevisionOfItsCommit() throws IOException {
        when(repository.supports()).thenReturn(new FeaturesBuilder(repository).setBranches(true).build());
        var source = sourceProject("Source");
        var data = created("Copy:hash");
        data.setBranch(BRANCH);
        data.setVersion("rev-2");
        when(projectCreationService.copyProject(repository, "Copy", null, source, "comment", null)).thenReturn(data);
        var id = idOfWritten(repository, data);

        var copy = controller.createProjectFromProject(repository, "Copy",
                new CreateFromProjectModel(sourceId("Source"), null, "comment", null));

        assertEquals(id, copy.id);
        assertEquals(BRANCH, copy.branch);
        assertEquals("rev-2", copy.revision);
    }

    /** An id no project of the workspace has, a name or an id of an earlier OpenL Studio among them. */
    @Test
    void copyOfAnUnknownSourceIsNotFound() {
        var request = new CreateFromProjectModel(sourceId("Missing"), null, "comment", null);

        var error = assertThrows(NotFoundException.class,
                () -> controller.createProjectFromProject(repository, "Copy", request));

        assertEquals("openl.error.404.project.identifier.message", error.getErrorCode());
        verify(projectCreationService, never()).copyProject(any(Repository.class), any(), any(),
                any(RulesProject.class), any(), any());
    }

    @Test
    void archiveIndexFailureKeepsFinalizedAclAndTags() throws Exception {
        when(aclProjectsHelper.hasCreateProjectPermission(REPOSITORY_ID)).thenReturn(true);
        var archive = mock(MultipartFile.class);
        when(archive.getOriginalFilename()).thenReturn("Project.zip");
        when(archive.getInputStream()).thenReturn(InputStream.nullInputStream());
        var data = new FileData();
        data.setName("Project");
        when(zipProjectSaveStrategy.save(eq(repository), any(CreateUpdateProjectModel.class), any(Path.class)))
                .thenReturn(data);
        doThrow(new ConflictException("project.indexing.incomplete.message"))
                .when(projectCreationService).awaitProjectVisibility(repository);

        var archives = List.of(archive);
        assertThrows(ConflictException.class,
                () -> controller.createProject(repository, "Project", null, "comment", archives, null,
                        null, null, "Models", "rules/Models.xlsx", "Algorithms", "rules/Algorithms.xlsx",
                        false, null, null, false));

        verify(projectCreationService).finishArchiveUpload(any(AProject.class), eq(false), any());
        verify(projectCreationService).registerExtensibleTags(any(AProject.class));
        verify(projectCreationService, never()).refreshWorkspaceAfterDesignChange();
    }

    /** An archive overwriting a project the repository does not hold creates it, so it takes a create grant. */
    @Test
    void anArchiveOverwritingAMissingProjectTakesACreateGrant() throws Exception {
        when(aclProjectsHelper.hasCreateProjectPermission(REPOSITORY_ID)).thenReturn(false);
        when(designRepositoryAclService.isGranted(REPOSITORY_ID, "Project", List.of(BasePermission.WRITE)))
                .thenReturn(true);
        var archives = List.of(archive());

        assertThrows(ForbiddenException.class, () -> overwrite(archives));

        verify(zipProjectSaveStrategy, never()).save(any(Repository.class), any(CreateUpdateProjectModel.class),
                any(Path.class));
    }

    /** An archive overwriting a project the repository holds takes a write grant on the project only. */
    @Test
    void anArchiveOverwritingAnExistingProjectTakesAWriteGrant() throws Exception {
        when(aclProjectsHelper.hasCreateProjectPermission(REPOSITORY_ID)).thenReturn(false);
        when(createUpdateProjectModelValidator.hasProjectInTarget(any(CreateUpdateProjectModel.class),
                eq(repository))).thenReturn(true);
        overwritingIsAllowed();

        overwrite(List.of(archive()));

        verify(zipProjectSaveStrategy).save(eq(repository), any(CreateUpdateProjectModel.class), any(Path.class));
    }

    private ProjectViewModel overwrite(List<MultipartFile> archives) throws IOException {
        return controller.createProject(repository, "Project", null, "comment", archives, null, null, null,
                "Models", "rules/Models.xlsx", "Algorithms", "rules/Algorithms.xlsx", true, null, null, false);
    }

    private static MultipartFile archive() throws IOException {
        return file("Project.zip");
    }

    private static MultipartFile file(String name) throws IOException {
        var file = mock(MultipartFile.class);
        when(file.getOriginalFilename()).thenReturn(name);
        when(file.getInputStream()).thenReturn(InputStream.nullInputStream());
        return file;
    }

    /** Every creation waits for the lock of the repository before it writes. */
    @ParameterizedTest
    @EnumSource(CreationWay.class)
    void aCreationIsRefusedWhileAnotherOneHoldsTheRepository(CreationWay way) {
        sourceProject("Source");
        when(projectCreationLock.acquire(REPOSITORY_ID))
                .thenThrow(new ConflictException("project.create.busy.message"));

        var refused = assertThrows(ConflictException.class, () -> create(way));

        assertEquals("openl.error.409.project.create.busy.message", refused.getErrorCode());
        verifyNoInteractions(projectCreationTargetResolver, projectCreationService, zipProjectSaveStrategy);
    }

    /** The previous request can take the name, so the check runs under the lock too. A refusal frees the lock. */
    @ParameterizedTest
    @EnumSource(CreationWay.class)
    void aCreationIsCheckedUnderTheLockOfTheRepository(CreationWay way) {
        sourceProject("Source");
        doNothing().doThrow(new ConflictException("duplicated.project.message"))
                .when(validationProvider)
                .validate(any(), eq(createUpdateProjectModelValidator));

        var refused = assertThrows(ConflictException.class, () -> create(way));

        assertEquals("openl.error.409.duplicated.project.message", refused.getErrorCode());
        var order = inOrder(projectCreationLock, validationProvider, repositoryLock);
        order.verify(projectCreationLock).acquire(REPOSITORY_ID);
        order.verify(validationProvider).validate(any(), eq(createUpdateProjectModelValidator));
        order.verify(repositoryLock).close();
        verifyNoInteractions(projectCreationTargetResolver, projectCreationService, zipProjectSaveStrategy);
    }

    /** A long upload does not hold the lock. */
    @ParameterizedTest
    @ValueSource(strings = {"Project.zip", "rules.xml"})
    void theContentIsReceivedBeforeTheLockIsTaken(String name) throws IOException {
        var file = file(name);
        when(projectCreationLock.acquire(REPOSITORY_ID))
                .thenThrow(new ConflictException("project.create.busy.message"));

        var files = List.of(file);
        assertThrows(ConflictException.class, () -> createFrom(files, null));

        verify(file).getInputStream();
    }

    /** Archives that overwrite different projects do not wait for each other. They do not wait for the creations. */
    @Test
    void anArchiveOverwritingAProjectLocksThatProjectOnly() throws IOException {
        when(createUpdateProjectModelValidator.hasProjectInTarget(any(CreateUpdateProjectModel.class),
                eq(repository))).thenReturn(true);
        overwritingIsAllowed();

        overwrite(List.of(archive()));

        verify(projectCreationLock).acquireProject(REPOSITORY_ID, BRANCH + "\nDESIGN/rules/Project");
        verify(projectCreationLock, never()).acquire(any());
        verify(projectLock).close();
    }

    @Test
    void anArchiveOverwritingAMissingProjectIsACreation() throws IOException {
        overwritingIsAllowed();

        overwrite(List.of(archive()));

        var order = inOrder(projectCreationLock, zipProjectSaveStrategy, repositoryLock, projectLock);
        order.verify(projectCreationLock).acquireProject(REPOSITORY_ID, BRANCH + "\nDESIGN/rules/Project");
        order.verify(projectLock).close();
        order.verify(projectCreationLock).acquire(REPOSITORY_ID);
        order.verify(projectCreationLock).acquireProject(REPOSITORY_ID, BRANCH + "\nDESIGN/rules/Project");
        order.verify(zipProjectSaveStrategy).save(eq(repository), any(CreateUpdateProjectModel.class),
                any(Path.class));
        order.verify(projectLock).close();
        order.verify(repositoryLock).close();
    }

    /** An archive that overwrites the new project waits until its creator has access to it. */
    @ParameterizedTest
    @EnumSource(CreationWay.class)
    void aCreationLocksTheFolderOfTheProjectToo(CreationWay way) {
        sourceProject("Source");
        when(projectCreationLock.acquireProject(eq(REPOSITORY_ID), nullable(String.class)))
                .thenThrow(new ConflictException("project.locked.message"));

        var refused = assertThrows(ConflictException.class, () -> create(way));

        assertEquals("openl.error.409.project.locked.message", refused.getErrorCode());
        var order = inOrder(projectCreationLock, repositoryLock);
        order.verify(projectCreationLock).acquire(REPOSITORY_ID);
        order.verify(projectCreationLock).acquireProject(eq(REPOSITORY_ID), nullable(String.class));
        order.verify(repositoryLock).close();
        verifyNoInteractions(projectCreationService);
    }

    private void overwritingIsAllowed() throws IOException {
        when(designRepositoryAclService.isGranted(REPOSITORY_ID, "Project", List.of(BasePermission.WRITE)))
                .thenReturn(true);
        when(zipProjectSaveStrategy.folderOf(eq(repository), any(CreateUpdateProjectModel.class)))
                .thenReturn("DESIGN/rules/Project");
        when(zipProjectSaveStrategy.save(eq(repository), any(CreateUpdateProjectModel.class), any(Path.class)))
                .thenReturn(created("Project"));
    }

    /** An archive names the folder of the project. Any other source names the parent folder. */
    @ParameterizedTest
    @CsvSource({"ARCHIVE,shelf", "FILES,shelf/Project", "TEMPLATE,shelf/Project", "COPY,shelf/Project"})
    void theFolderCheckedIsTheFolderWritten(CreationWay way, String checked) {
        sourceProject("Source");
        path = "shelf";

        assertEquals(checked, modelChecked(way).getFullPath());
    }

    /** Only an archive overwrites a project. */
    @ParameterizedTest
    @CsvSource({"ARCHIVE,true", "FILES,false", "TEMPLATE,false"})
    void onlyAnArchiveOverwritesAProject(CreationWay way, boolean overwrites) {
        overwrite = true;

        assertEquals(overwrites, modelChecked(way).isOverwrite());
    }

    /** The model that the checks of the repository get. The checks refuse the project, so there is no write. */
    private CreateUpdateProjectModel modelChecked(CreationWay way) {
        var model = ArgumentCaptor.forClass(CreateUpdateProjectModel.class);
        doThrow(new ConflictException("duplicated.project.message"))
                .when(validationProvider)
                .validate(model.capture(), eq(createUpdateProjectModelValidator));
        assertThrows(ConflictException.class, () -> create(way));
        return model.getValue();
    }

    private enum CreationWay {
        ARCHIVE, FILES, TEMPLATE, COPY
    }

    private ProjectViewModel create(CreationWay way) throws IOException {
        return switch (way) {
            case ARCHIVE -> createFrom(List.of(file("Project.zip")), null);
            case FILES -> createFrom(List.of(file("rules.xml")), null);
            case TEMPLATE -> createFrom(null, "Sample Project");
            case COPY -> controller.createProjectFromProject(repository, "Project",
                    new CreateFromProjectModel(sourceId("Source"), path, "comment", null));
        };
    }

    private ProjectViewModel createFrom(@Nullable List<MultipartFile> files, @Nullable String template)
            throws IOException {
        return controller.createProject(repository, "Project", path, "comment", files, "predefined", "templates",
                template, "Models", "rules/Models.xlsx", "Algorithms", "rules/Algorithms.xlsx", overwrite, null, null,
                false);
    }

    @Test
    void createProjectFromProjectRequestBodyIsValidated() throws NoSuchMethodException {
        var method = DesignTimeRepositoryController.class.getMethod("createProjectFromProject", Repository.class,
                String.class, CreateFromProjectModel.class);
        var requestParameter = method.getParameters()[2];

        assertTrue(requestParameter.isAnnotationPresent(Valid.class));
    }

    /** What the repository answers a project write with: the design folder the project is listed under. */
    private static FileData created(String indexedName) {
        var data = new FileData();
        data.setName("DESIGN/rules/" + indexedName);
        return data;
    }

    /** The id the creation service tells for what a write answered. */
    private ProjectId idOfWritten(Repository target, FileData data) {
        var id = ProjectIds.of(REPOSITORY_ID, data.getName());
        when(projectCreationService.idOfWritten(target, data)).thenReturn(id);
        return id;
    }

    /** The id of the project in the given design folder. */
    private static ProjectId sourceId(String folder) {
        return ProjectIds.of(REPOSITORY_ID, "DESIGN/rules/" + folder);
    }

    /** The project the request names as its source, as the id converter finds it. */
    private RulesProject sourceProject(String folder) {
        var source = mock(RulesProject.class);
        when(source.getBusinessName()).thenReturn(folder);
        when(projectIdConverter.find(sourceId(folder))).thenReturn(source);
        return source;
    }

    private void rejectRequestedBranch(String branch) {
        when(repository.supports()).thenReturn(new FeaturesBuilder(repository).setBranches(true).build());
        doThrow(new ConflictException("repository.branch.message"))
                .when(bypassService)
                .requireBypassOrThrow(repository, branch, REPOSITORY_ID, false);
    }

}
