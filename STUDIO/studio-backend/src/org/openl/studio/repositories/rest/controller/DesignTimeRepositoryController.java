package org.openl.studio.repositories.rest.controller;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

import com.fasterxml.jackson.annotation.JsonView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Encoding;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.security.acls.domain.BasePermission;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.Comments;
import org.openl.rules.project.abstraction.ProjectStatus;
import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.rest.acl.service.AclProjectsHelper;
import org.openl.rules.webstudio.web.repository.CommentValidator;
import org.openl.rules.webstudio.web.repository.project.ProjectFile;
import org.openl.security.acl.repository.RepositoryAclService;
import org.openl.security.acl.utils.AclPathUtils;
import org.openl.studio.audit.service.ProjectAuditor;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.common.exception.ForbiddenException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.common.model.GenericView;
import org.openl.studio.common.validation.BeanValidationProvider;
import org.openl.studio.common.validation.FileIntegrityValidator;
import org.openl.studio.projects.converter.ProjectIdConverter;
import org.openl.studio.projects.model.ProjectViewModel;
import org.openl.studio.projects.service.protection.ProtectedBranchBypassService;
import org.openl.studio.repositories.model.CreateFromProjectModel;
import org.openl.studio.repositories.model.CreateUpdateProjectModel;
import org.openl.studio.repositories.model.ProjectTemplateGroup;
import org.openl.studio.repositories.model.RepositoryConfigModel;
import org.openl.studio.repositories.model.RepositoryViewModel;
import org.openl.studio.repositories.rest.resolver.DesignRepository;
import org.openl.studio.repositories.service.DesignTimeRepositoryService;
import org.openl.studio.repositories.service.ProjectCreationLock;
import org.openl.studio.repositories.service.ProjectCreationService;
import org.openl.studio.repositories.service.ProjectCreationTargetResolver;
import org.openl.studio.repositories.service.RepositoryConfigService;
import org.openl.studio.repositories.service.ZipProjectSaveStrategy;
import org.openl.studio.repositories.validator.CreateUpdateProjectModelValidator;
import org.openl.studio.repositories.validator.ZipArchiveValidator;
import org.openl.util.FileTool;
import org.openl.util.FileTypeHelper;
import org.openl.util.FileUtils;
import org.openl.util.IOUtils;
import org.openl.util.StringUtils;

// {repo-name} is bound by RepositoryNamedValueArgumentResolver through @DesignRepository, which Sonar does not
// recognize as a path variable binding.
@SuppressWarnings("java:S6856")
@RestController
@Validated
@RequestMapping(value = "/repos", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Design Repository")
@RequiredArgsConstructor
public class DesignTimeRepositoryController {

    @Qualifier("designRepositoryAclService")
    private final RepositoryAclService designRepositoryAclService;
    private final BeanValidationProvider validationProvider;
    private final CreateUpdateProjectModelValidator createUpdateProjectModelValidator;
    private final ZipArchiveValidator zipArchiveValidator;
    private final ZipProjectSaveStrategy zipProjectSaveStrategy;
    private final ProjectCreationLock projectCreationLock;
    private final AclProjectsHelper aclProjectsHelper;
    private final DesignTimeRepositoryService designTimeRepositoryService;
    private final ProtectedBranchBypassService bypassService;
    private final ProjectCreationService projectCreationService;
    private final ProjectCreationTargetResolver projectCreationTargetResolver;
    private final RepositoryConfigService repositoryConfigService;
    private final ProjectIdConverter projectIdConverter;
    private final ProjectAuditor auditor;

    @GetMapping
    @Operation(summary = "repos.get-repository-list.summary", description = "repos.get-repository-list.desc")
    @ApiResponse(responseCode = "200", description = "repos.get-repository-list.200.desc")
    public List<RepositoryViewModel> getRepositoryList() {
        return designTimeRepositoryService.getRepositoryList();
    }

    @GetMapping("/{repo-name}/config")
    @Operation(summary = "repos.get-config.summary", description = "repos.get-config.desc")
    public RepositoryConfigModel getConfig(@DesignRepository("repo-name") Repository repository) {
        // Creating a project needs the repository itself, so the settings of its forms are read here. A
        // form of an existing project reads them through the project instead, because access may be granted
        // on the project alone.
        return repositoryConfigService.getConfig(repository.getId());
    }

    @Operation(summary = "repos.list-branches.summary", description = "repos.list-branches.desc")
    @GetMapping("/{repo-name}/branches")
    public List<String> listBranches(@DesignRepository("repo-name") Repository repository) throws IOException {
        return designTimeRepositoryService.getBranches(repository);
    }

    @PutMapping(value = "/{repo-name}/projects/{project-name}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "repos.create-project.summary", description = "repos.create-project.desc")
    @JsonView(GenericView.CreateOrUpdate.class)
    public ProjectViewModel createProject(@DesignRepository("repo-name") Repository repository,
                                          @Parameter(description = "repos.create-project.param.project-name.desc") @PathVariable("project-name") String projectName,
                                          @Parameter(description = "repos.create-project.param.path.desc") @RequestParam(value = "path", required = false) String path,
                                          @Parameter(description = "repos.create-project.param.comment.desc") @RequestParam(value = "comment", required = false)
                                          @Size(max = CommentValidator.MAX_COMMENT_LENGTH, message = "{openl.constraints.comment.too-long.message}") String comment,
                                          @Parameter(description = "repos.create-project.param.template.desc", content = @Content(encoding = @Encoding(contentType = "application/octet-stream"))) @RequestParam(value = "template", required = false) List<MultipartFile> files,
                                          @Parameter(description = "repos.create-project.param.template-type.desc") @RequestParam(value = "templateType", required = false) String templateType,
                                          @Parameter(description = "repos.create-project.param.template-category.desc") @RequestParam(value = "templateCategory", required = false) String templateCategory,
                                          @Parameter(description = "repos.create-project.param.template-name.desc") @RequestParam(value = "templateName", required = false) String templateName,
                                          @Parameter(description = "repos.create-project.param.models-module-name.desc") @RequestParam(value = "modelsModuleName", defaultValue = "Models") String modelsModuleName,
                                          @Parameter(description = "repos.create-project.param.models-path.desc") @RequestParam(value = "modelsPath", defaultValue = "rules/Models.xlsx") String modelsPath,
                                          @Parameter(description = "repos.create-project.param.algorithms-module-name.desc") @RequestParam(value = "algorithmsModuleName", defaultValue = "Algorithms") String algorithmsModuleName,
                                          @Parameter(description = "repos.create-project.param.algorithms-path.desc") @RequestParam(value = "algorithmsPath", defaultValue = "rules/Algorithms.xlsx") String algorithmsPath,
                                          @Parameter(description = "repos.create-project.param.overwrite.desc") @RequestParam(value = "overwrite", required = false, defaultValue = "false") Boolean overwrite,
                                          @Parameter(description = "repos.create-project.param.status.desc", schema = @Schema(allowableValues = {"OPENED", "CLOSED"})) @RequestParam(value = "status", required = false) @Nullable ProjectStatus status,
                                          @Parameter(description = "repos.create-project.param.branch.desc") @RequestParam(value = "branch", required = false) @Nullable String branch,
                                          @Parameter(description = "repos.create-project.param.force.desc") @RequestParam(value = "force", required = false, defaultValue = "false") boolean force) throws IOException {
        var hasFiles = files != null && !files.isEmpty();
        var archiveUpload = hasFiles && files.size() == 1 && FileTypeHelper.isZipFile(files.getFirst().getOriginalFilename());
        if (!hasFiles && StringUtils.isBlank(templateName)) {
            throw new BadRequestException("repos.create-project.no-source.message");
        }

        var model = archiveUpload
                ? validated(new CreateUpdateProjectModel(repository.getId(), getUserName(),
                        StringUtils.trimToNull(projectName), StringUtils.trimToNull(path),
                        resolveCreateComment(repository, projectName, comment), overwrite, branch))
                : validatedCreateModel(repository, projectName, path, comment, branch);

        // Only an archive overwrites a project. Any other request needs a create grant.
        if (!model.isOverwrite()) {
            requireCreatePermission(repository);
        }
        allowedToPushRequestedBranch(repository, branch, force);

        WrittenProject written;
        if (model.isOverwrite()) {
            written = overwriteFromArchive(repository, files.getFirst(), model, path, force);
        } else if (archiveUpload) {
            written = withArchive(files.getFirst(), projectName, archive -> create(repository, model, force,
                    target -> saveArchive(target, model, archive)));
        } else if (hasFiles) {
            written = createFromFiles(repository, model, files, modelsPath, algorithmsPath, modelsModuleName,
                    algorithmsModuleName, force);
        } else {
            written = create(repository, model, force, target -> projectCreationService.createFromTemplate(target,
                    model.getProjectName(), model.getPath(), templateType, templateCategory, templateName,
                    model.getComment(), null));
        }
        // Content-based creation historically leaves a project opened. An archive stays closed unless the caller
        // explicitly requests otherwise.
        var effectiveStatus = status == null && !archiveUpload ? ProjectStatus.VIEWING : status;
        projectCreationService.applyStatusAfterCreate(written.repository(),
                FileUtils.getName(written.data().getName()), effectiveStatus);
        return toViewModel(written);
    }

    /**
     * Creates a project while no other request creates one in the repository.
     *
     * <p>The caller receives and verifies the content first, so a long upload does not hold the lock.
     */
    private WrittenProject create(Repository repository, CreateUpdateProjectModel model, boolean force,
                                  ProjectWriter writer) throws IOException {
        try (var ignored = projectCreationLock.acquire(repository.getId())) {
            // The previous request can take the name or the folder during the wait.
            validationProvider.validate(model, createUpdateProjectModelValidator);
            var target = projectCreationTargetResolver.resolve(repository, model.getBranch());
            allowedToPush(target, model.getBranch(), force);
            // An archive can find the new project before its creator gets access to it. The archive then waits.
            try (var ignoredToo = projectCreationLock.acquireProject(repository.getId(),
                    lockedProject(target, model))) {
                return written(target, model, writer.write(target));
            }
        }
    }

    /**
     * Overwrites a project with an archive. Archives of different projects do not wait for each other.
     *
     * <p>When the target does not hold the project, the archive creates it, as any other request does.
     */
    private WrittenProject overwriteFromArchive(Repository repository, MultipartFile file,
                                                CreateUpdateProjectModel model, String path,
                                                boolean force) throws IOException {
        var target = projectCreationTargetResolver.resolve(repository, model.getBranch(), false);
        checkOverwritePermission(target, path, model.getProjectName());
        allowedToPush(target, model.getBranch(), force);
        return withArchive(file, model.getProjectName(), archive -> {
            try (var ignored = projectCreationLock.acquireProject(repository.getId(), lockedProject(target, model))) {
                if (createUpdateProjectModelValidator.hasProjectInTarget(model, target)) {
                    validationProvider.validate(model, createUpdateProjectModelValidator);
                    return written(target, model, saveArchive(target, model, archive));
                }
            }
            // A creation takes the lock of the repository first, so the lock of the project is free by now.
            requireCreatePermission(repository);
            return create(repository, model, force, repo -> saveArchive(repo, model, archive));
        });
    }

    /** The folder a request writes to, with its branch. */
    private String lockedProject(Repository target, CreateUpdateProjectModel model) {
        var folder = zipProjectSaveStrategy.folderOf(target, model);
        return target.supports().branches() ? ((BranchRepository) target).getBranch() + '\n' + folder : folder;
    }

    private WrittenProject written(Repository target, CreateUpdateProjectModel model, FileData data) {
        recordBypass(target, model.getProjectName());
        return new WrittenProject(target, data);
    }

    private void checkOverwritePermission(Repository targetRepository, String path, String projectName) {
        String pathInRepo = targetRepository.supports().mappedFolders()
                ? AclPathUtils.concatPaths(path, projectName)
                : projectName;
        if (!designRepositoryAclService
                .isGranted(targetRepository.getId(), pathInRepo, List.of(BasePermission.WRITE))) {
            throw new ForbiddenException();
        }
    }

    /** Receives an archive into a temporary file, verifies the file and gives it to the writer. Then deletes it. */
    private WrittenProject withArchive(MultipartFile file, String projectName,
                                       ArchiveWriter writer) throws IOException {
        var archive = FileTool.createTempFile(projectName, ".zip");
        try {
            IOUtils.copyAndClose(file.getInputStream(), Files.newOutputStream(archive));
            validationProvider.validate(archive, zipArchiveValidator);
            return writer.write(archive);
        } finally {
            FileUtils.deleteQuietly(archive);
        }
    }

    private FileData saveArchive(Repository repository, CreateUpdateProjectModel model, Path archiveTmp)
            throws IOException {
        var folderAcl = projectCreationService.folderAcl(repository,
                zipProjectSaveStrategy.folderOf(repository, model));
        var data = zipProjectSaveStrategy.save(repository, model, archiveTmp);
        var project = new AProject(repository, data);
        projectCreationService.finishArchiveUpload(project, model.isOverwrite(), folderAcl);
        projectCreationService.registerExtensibleTags(project);
        projectCreationService.awaitProjectVisibility(repository);
        projectCreationService.refreshWorkspaceAfterDesignChange();
        return data;
    }

    // The method takes the fields of the project creation form that uploaded files use.
    @SuppressWarnings("java:S107")
    private WrittenProject createFromFiles(Repository repository, CreateUpdateProjectModel model,
                                           List<MultipartFile> files, String modelsPath, String algorithmsPath,
                                           String modelsModuleName, String algorithmsModuleName,
                                           boolean force) throws IOException {
        var projectFiles = new ArrayList<ProjectFile>();
        try {
            for (MultipartFile file : files) {
                var projectFile = new ProjectFile(file.getOriginalFilename(), file.getInputStream());
                projectFiles.add(projectFile);
                verifyIntegrity(projectFile);
            }
            return create(repository, model, force, target -> projectCreationService.createFromFiles(target,
                    model.getProjectName(), model.getPath(), projectFiles, model.getComment(), modelsPath,
                    algorithmsPath, modelsModuleName, algorithmsModuleName, null));
        } finally {
            projectFiles.forEach(ProjectFile::destroy);
        }
    }

    /**
     * Verifies that an uploaded workbook or archive arrived complete, so a project is never created
     * from a module that was cut short on its way here. A file of any other type is left alone.
     */
    private static void verifyIntegrity(ProjectFile file) throws IOException {
        if (!FileIntegrityValidator.isVerified(file.getName())) {
            return;
        }
        var buffered = file.getTempFile().toPath();
        try {
            FileIntegrityValidator.verify(file.getName(), buffered);
        } catch (IOException e) {
            throw FileIntegrityValidator.damagedContent(file.getName(), e);
        }
    }

    @GetMapping("/project-templates")
    @Operation(summary = "repos.list-project-templates.summary", description = "repos.list-project-templates.desc")
    public List<ProjectTemplateGroup> getProjectTemplates() {
        return projectCreationService.listTemplates();
    }

    @PostMapping(value = "/{repo-name}/projects/{project-name}/from-project", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "repos.create-from-project.summary", description = "repos.create-from-project.desc")
    public ProjectViewModel createProjectFromProject(@DesignRepository("repo-name") Repository repository,
                                                     @Parameter(description = "repos.create-from-project.param.project-name.desc") @PathVariable("project-name") String projectName,
                                                     @Valid @RequestBody CreateFromProjectModel request)
            throws IOException {
        requireCreatePermission(repository);
        // The source is resolved first: the default comment names the project that is actually copied. Reading it is
        // the copy's own check to make, so that a refusal carries the endpoint's message.
        var source = projectIdConverter.find(request.sourceProject());
        if (source == null) {
            throw new NotFoundException("project.identifier.message");
        }
        // Validate the target name and path before copying. Repositories that store comments get the standard
        // "Copied from" comment when the comment is omitted.
        String comment = null;
        if (repository.supports().comments()) {
            comment = StringUtils.isNotBlank(request.comment()) ? request.comment()
                    : Comments.copiedFrom(source.getBusinessName());
        }
        var model = validatedCreateModel(repository, projectName, request.path(), comment, request.branch());
        allowedToPushRequestedBranch(repository, request.branch(), false);
        var written = create(repository, model, false, target -> projectCreationService.copyProject(target,
                model.getProjectName(), model.getPath(), source, model.getComment(), request.revision()));
        return toViewModel(written);
    }

    private void requireCreatePermission(Repository repository) {
        if (!aclProjectsHelper.hasCreateProjectPermission(repository.getId())) {
            throw new ForbiddenException();
        }
    }

    /** The checked model of a new project in the given folder. Such a project never overwrites another one. */
    private CreateUpdateProjectModel validatedCreateModel(Repository repository,
                                                          String projectName,
                                                          String path,
                                                          @Nullable String comment,
                                                          @Nullable String branch) {
        return validated(CreateUpdateProjectModel.inFolder(repository.getId(), getUserName(),
                StringUtils.trimToNull(projectName), StringUtils.trimToNull(path),
                resolveCreateComment(repository, projectName, comment), branch));
    }

    /** Checks the name, the path and the comment of a project. Then checks that the repository can take the project. */
    private CreateUpdateProjectModel validated(CreateUpdateProjectModel model) {
        validationProvider.validate(model);
        validationProvider.validate(model, createUpdateProjectModelValidator);
        return model;
    }

    private @Nullable String resolveCreateComment(Repository repository, String projectName, @Nullable String comment) {
        if (!repository.supports().comments()) {
            return null;
        }
        return StringUtils.isNotBlank(comment) ? comment
                : Comments.createProject(projectName);
    }

    /**
     * The answer to a project create or copy: the id the project lists under, and the branch and the revision the
     * write made.
     */
    private ProjectViewModel toViewModel(WrittenProject written) {
        var repository = written.repository();
        var data = written.data();
        var builder = ProjectViewModel.builder().id(projectCreationService.idOfWritten(repository, data));
        if (repository.supports().branches()) {
            builder.branch(data.getBranch());
        }
        builder.revision(data.getVersion());
        return builder.build();
    }

    private String getUserName() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth.getName();
    }

    /**
     * Refuses a write to a protected branch unless the user may bypass its protection and confirmed it.
     *
     * <p>A branch the request named is checked before it is resolved, so it is not checked again when it resolves to
     * the same name: a bypass is asked for once. A name the resolution spells otherwise, such as
     * {@code MAIN} for the branch {@code main}, is checked as it resolves, since protection patterns can tell case.
     */
    private void allowedToPush(Repository repo, @Nullable String checkedBranch, boolean force) {
        if (repo.supports().branches()) {
            var branchRepo = (BranchRepository) repo;
            if (checkedBranch == null || !checkedBranch.trim().equals(branchRepo.getBranch())) {
                bypassService.requireBypassOrThrow(branchRepo, branchRepo.getBranch(), repo.getId(), force);
            }
        }
    }

    /**
     * Records the bypass of the protection of the branch a project was just written to, when the branch is protected.
     */
    private void recordBypass(Repository repo, String projectName) {
        if (repo.supports().branches()) {
            var branchRepo = (BranchRepository) repo;
            auditor.bypassed(branchRepo, branchRepo.getBranch(), projectName);
        }
    }

    private void allowedToPushRequestedBranch(Repository repo, @Nullable String requestedBranch, boolean force) {
        var branch = StringUtils.trimToNull(requestedBranch);
        if (branch != null && repo.supports().branches()) {
            bypassService.requireBypassOrThrow((BranchRepository) repo, branch, repo.getId(), force);
        }
    }

    /** A new or overwritten project, and the repository on the branch that holds it. */
    private record WrittenProject(Repository repository, FileData data) {
    }

    @FunctionalInterface
    private interface ProjectWriter {
        FileData write(Repository target) throws IOException;
    }

    @FunctionalInterface
    private interface ArchiveWriter {
        WrittenProject write(Path archive) throws IOException;
    }
}
