package org.openl.studio.repositories.service;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.util.function.Function;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.api.RepositoryDelegate;
import org.openl.studio.audit.service.ProjectAuditor;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.ForbiddenException;
import org.openl.studio.common.validation.BeanValidationProvider;
import org.openl.studio.projects.validator.NewBranchValidator;
import org.openl.util.StringUtils;

/**
 * Resolves the repository view used to create a project.
 *
 * <p>An existing branch is selected directly. In an empty repository, the requested branch is prepared for its
 * first commit. Otherwise, an absent branch is validated and created from the repository base branch. Omitting the
 * branch preserves the repository's configured view.
 */
@Service
@RequiredArgsConstructor
public class ProjectCreationTargetResolver {

    private final BeanValidationProvider validationProvider;
    private final Function<BranchRepository, NewBranchValidator> newBranchValidatorFactory;
    private final ProjectAuditor auditor;

    public Repository resolve(Repository repository, @Nullable String requestedBranch) {
        return resolve(repository, requestedBranch, true);
    }

    public Repository resolve(Repository repository, @Nullable String requestedBranch, boolean allowBranchCreation) {
        var branch = StringUtils.trimToNull(requestedBranch);
        if (branch == null) {
            return repository;
        }
        if (!repository.supports().branches()) {
            throw new ConflictException("repository.branch.unsupported.message");
        }

        var branchRepository = (BranchRepository) repository;
        var rawRepository = unwrap(branchRepository);
        if (branch.equalsIgnoreCase(rawRepository.getBaseBranch())) {
            return repository;
        }
        try {
            if (rawRepository.branchExists(branch)) {
                branch = canonicalBranchName(rawRepository, branch);
            } else {
                if (!allowBranchCreation) {
                    throw new ConflictException("repository.branch.message");
                }
                validationProvider.validate(branch, newBranchValidatorFactory.apply(rawRepository));
                if (!rawRepository.listBranches().isEmpty()) {
                    branchRepository.createRepositoryBranch(branch, rawRepository.getBaseBranch());
                    auditor.branchCreated(rawRepository.getId(), branch, rawRepository.getBaseBranch(), null);
                }
            }
            return branchRepository.forBranch(branch);
        } catch (AccessDeniedException e) {
            throw new ForbiddenException();
        } catch (IOException e) {
            throw new ConflictException("project.create.branch.failed.message", branch).causedBy(e);
        }
    }

    private static String canonicalBranchName(BranchRepository repository, String branch) throws IOException {
        return repository.listBranches()
                .stream()
                .filter(candidate -> candidate.equalsIgnoreCase(branch))
                .findFirst()
                .orElse(branch);
    }

    private static BranchRepository unwrap(BranchRepository repository) {
        Repository current = repository;
        while (current instanceof RepositoryDelegate delegate) {
            current = delegate.getOriginal();
        }
        return (BranchRepository) current;
    }
}
