package org.openl.studio.repositories.validator;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.Errors;
import org.springframework.validation.Validator;

import org.openl.rules.common.ProjectException;
import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.AProjectFolder;
import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.webstudio.web.repository.CommentValidator;
import org.openl.rules.workspace.dtr.BranchedProject.BranchEntry;
import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.rules.workspace.dtr.FolderMapper;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.NotFoundException;
import org.openl.studio.projects.validator.NewBranchValidator;
import org.openl.studio.repositories.model.CreateUpdateProjectModel;
import org.openl.studio.repositories.service.BranchRepositories;
import org.openl.util.RuntimeExceptionWrapper;
import org.openl.util.StringUtils;

@Component
@RequiredArgsConstructor
public class CreateUpdateProjectModelValidator implements Validator {

    private static final String BRANCH_FIELD = "branch";

    private final DesignTimeRepository designTimeRepository;
    private final Function<BranchRepository, NewBranchValidator> newBranchValidatorFactory;

    @Override
    public boolean supports(Class<?> aClass) {
        return aClass == CreateUpdateProjectModel.class;
    }

    @Override
    public void validate(Object o, Errors errors) {
        var model = (CreateUpdateProjectModel) o;
        getTargetRepository(model, errors).ifPresent(repository -> {
            if (model.isOverwrite() && hasProjectInTarget(model, repository)) {
                validateProjectUpdate(model, repository);
            } else {
                validateProjectCreation(model, repository);
            }

            if (!repository.supports().mappedFolders() && StringUtils.isNotBlank(model.getPath())) {
                errors.rejectValue("path", "repo.not-supported.path.message");
            }
        });

        try {
            CommentValidator.forRepo(model.getRepoName()).validate(model.getComment());
        } catch (Exception e) {
            errors.rejectValue("comment",
                    "repo.invalid.comment.message",
                    new String[]{e.getMessage()},
                    e.getMessage());
        }
    }

    private void validateProjectUpdate(CreateUpdateProjectModel model, Repository repository) {
        if (repository.supports().mappedFolders()) {
            try {
                var project = getProjectInTarget(model, repository);
                if (!Objects.equals(project.getRealPath(), model.getFullPath())) {
                    throw new NotFoundException("project.message", model.getProjectName());
                }
                if (project.isDeleted()) {
                    throw new ConflictException("project.deleted.message", model.getProjectName());
                }
            } catch (ProjectException e) {
                throw new NotFoundException("project.message", model.getProjectName());
            }
        }
    }

    /**
     * Whether the repository a project is written to already holds the project the model names, on the branch the
     * repository stands on.
     */
    public boolean hasProjectInTarget(CreateUpdateProjectModel model, Repository repository) {
        if (repository.supports().branches()) {
            return findProjectInTargetBranch(model, repository).isPresent();
        }
        return designTimeRepository.hasProject(model.getRepoName(), model.getProjectName());
    }

    private AProject getProjectInTarget(CreateUpdateProjectModel model, Repository repository) throws ProjectException {
        if (repository.supports().branches()) {
            var targetBranch = ((BranchRepository) repository).getBranch();
            return findProjectInTargetBranch(model, repository)
                    .orElseThrow(() -> new ProjectException(
                            "Project ''{0}'' is not found in branch ''{1}''.",
                            null,
                            model.getProjectName(),
                            targetBranch));
        }
        return designTimeRepository.getProject(model.getRepoName(), model.getProjectName());
    }

    private Optional<AProject> findProjectInTargetBranch(CreateUpdateProjectModel model, Repository repository) {
        var targetBranch = ((BranchRepository) repository).getBranch();
        return designTimeRepository.getBranchedProject(model.getRepoName(), model.getProjectName())
                .flatMap(project -> project.entry(targetBranch))
                .map(BranchEntry::project);
    }

    private void validateProjectCreation(CreateUpdateProjectModel model, Repository repository) {
        if (designTimeRepository.hasProjectInAnyBranch(model.getRepoName(), model.getProjectName())) {
            throw new ConflictException("duplicated.project.message");
        }
        if (repository.supports().mappedFolders()) {
            requireFree(((FolderMapper) repository).getDelegate(), model.getFullPath(), "duplicated.project.1.message");
            final Path currentPath = Path.of(model.getFullPath());
            // The user cannot see every project, and a project can be in another folder on another branch.
            if (designTimeRepository.getProjectsInAllBranches(model.getRepoName())
                    .projects()
                    .stream()
                    .map(AProjectFolder::getRealPath)
                    .map(Path::of)
                    .anyMatch(path -> path.startsWith(currentPath) || currentPath.startsWith(path))) {
                throw new ConflictException("duplicated.project.2.message");
            }
        } else {
            // The list of the projects can miss a new project of another instance.
            requireFree(repository, designTimeRepository.getRulesLocation() + model.getProjectName(),
                    "duplicated.project.message");
        }
    }

    /** Asks the repository itself whether it holds the folder. */
    private static void requireFree(Repository repository, String folder, String takenMessage) {
        try {
            var written = repository.check(folder);
            if (written != null && !written.isDeleted()) {
                throw new ConflictException(takenMessage);
            }
        } catch (IOException e) {
            throw RuntimeExceptionWrapper.wrap(e);
        }
    }

    private Optional<Repository> getTargetRepository(CreateUpdateProjectModel model, Errors errors) {
        var repository = designTimeRepository.getRepository(model.getRepoName());
        if (StringUtils.isBlank(model.getBranch()) || !repository.supports().branches()) {
            return Optional.of(repository);
        }
        var branchRepository = (BranchRepository) repository;
        var branch = model.getBranch();
        var rawRepository = BranchRepositories.unwrap(branchRepository);
        if (branch.equalsIgnoreCase(rawRepository.getBaseBranch())) {
            return Optional.of(repository);
        }
        if (!rawRepository.isValidBranchName(branch)) {
            errors.rejectValue(BRANCH_FIELD, "branch.name.invalid.4.message");
            return Optional.empty();
        }
        try {
            if (rawRepository.branchExists(branch)) {
                branch = BranchRepositories.canonicalBranchName(rawRepository, branch);
                return Optional.of(branchRepository.forBranch(branch));
            }
            if (!validateNewBranch(rawRepository, branch, errors)) {
                return Optional.empty();
            }
            return Optional.of(repository);
        } catch (IOException e) {
            throw RuntimeExceptionWrapper.wrap(e);
        }
    }

    private boolean validateNewBranch(BranchRepository repository, String branch, Errors errors) {
        var branchErrors = new BeanPropertyBindingResult(branch, BRANCH_FIELD);
        newBranchValidatorFactory.apply(repository).validate(branch, branchErrors);
        branchErrors.getAllErrors().forEach(error -> errors.rejectValue(BRANCH_FIELD,
                error.getCode(),
                error.getArguments(),
                error.getDefaultMessage()));
        return !branchErrors.hasErrors();
    }
}
