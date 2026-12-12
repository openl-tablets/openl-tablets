package org.openl.studio.projects.service.merge;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Lookup;
import org.springframework.security.acls.domain.BasePermission;
import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;

import org.openl.rules.project.abstraction.AProjectArtefact;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.repository.api.BranchRepository;
import org.openl.rules.repository.api.RepositoryDelegate;
import org.openl.rules.repository.git.MergeConflictException;
import org.openl.rules.ui.WebStudio;
import org.openl.rules.workspace.uw.UserWorkspace;
import org.openl.security.acl.repository.RepositoryAclService;
import org.openl.studio.audit.service.ProjectAuditor;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.ForbiddenException;
import org.openl.studio.projects.model.merge.CheckMergeResult;
import org.openl.studio.projects.model.merge.CheckMergeStatus;
import org.openl.studio.projects.model.merge.MergeBlockedBy;
import org.openl.studio.projects.model.merge.MergeConflictInfo;
import org.openl.studio.projects.model.merge.MergeOpMode;
import org.openl.studio.projects.model.merge.MergeResult;
import org.openl.studio.projects.service.ProjectIndex;
import org.openl.studio.projects.service.protection.ProtectedBranchBypassService;
import org.openl.studio.projects.validator.ProjectStateValidator;

@Validated
@Service
@Slf4j
@RequiredArgsConstructor
public class ProjectsMergeServiceImpl implements ProjectsMergeService {

    private final ProjectStateValidator projectStateValidator;
    private final RepositoryAclService designRepositoryAclService;
    private final ProtectedBranchBypassService bypassService;
    private final MergeChangesService mergeChangesService;
    private final MergedWorkbookFormatting mergedWorkbookFormatting;
    private final ProjectAuditor auditor;

    @Override
    @NotNull
    public CheckMergeResult checkMerge(@NotNull RulesProject project,
                                       @NotBlank String otherBranch,
                                       @NotNull MergeOpMode mode) throws IOException {
        validateMerge(project, otherBranch);
        var repository = getBranchRepository(project);
        var branchPair = getBranchPair(currentBranch(project), otherBranch, mode);
        // Whether the branches differ is answered for everyone who may read the project: taking a
        // protected branch into your own is an ordinary operation, and even a user who may not write to
        // the target has to know whether their changes are already there — deleting a branch depends on it.
        var merged = repository.isMergedInto(branchPair.source(), branchPair.target());
        var blockedBy = mergeBlockedBy(project, repository, branchPair.target());
        return CheckMergeResult.builder()
                .sourceBranch(branchPair.source())
                .targetBranch(branchPair.target())
                .status(merged ? CheckMergeStatus.UP2DATE : CheckMergeStatus.MERGEABLE)
                .canMerge(blockedBy == null)
                .blockedBy(blockedBy)
                .scope(merged ? null : mergeChangesService.scopeOf(project,
                        repository,
                        branchPair.source(),
                        branchPair.target()))
                .build();
    }

    /**
     * What stands between the user and merging into the given branch, or {@code null} when nothing does.
     *
     * <p>A protected branch reports whether this user may still confirm the merge as a bypass, so the
     * caller can offer the confirmation instead of a refusal.
     */
    private @Nullable MergeBlockedBy mergeBlockedBy(RulesProject project, BranchRepository repository, String target) {
        if (repository.isBranchProtected(target)) {
            return bypassService.isBypassEligible(project) ? MergeBlockedBy.BYPASS_REQUIRED : MergeBlockedBy.PROTECTED_BRANCH;
        }
        return isLocked(getUserWorkspace(), project, repository, target) ? MergeBlockedBy.LOCKED : null;
    }

    private static boolean isLocked(UserWorkspace workspace,
                                    RulesProject project,
                                    BranchRepository repository,
                                    String targetBranch) {
        var lockEngine = workspace.getProjectsLockEngine();
        return lockEngine.getLockInfo(repository.getId(), targetBranch, project.getRealPath()).isLocked();
    }

    /**
     * The branch the project sits on. A project that passed {@link #validateMerge} sits on a branch of a repository
     * with branches, so it always has one.
     */
    private static String currentBranch(RulesProject project) {
        return Objects.requireNonNull(project.getBranch(), "A project merged sits on a branch");
    }

    private static BranchPair getBranchPair(String currentBranch, String otherBranch, MergeOpMode mode) {
        return switch (mode) {
            case RECEIVE -> new BranchPair(otherBranch, currentBranch);
            case SEND -> new BranchPair(currentBranch, otherBranch);
        };
    }

    private void validateMerge(RulesProject project, String otherBranch) throws IOException {
        if (!projectStateValidator.canMerge(project)) {
            throw new ConflictException("project.merge.invalid.state.message");
        }
        if (!hasMergePermission(project)) {
            throw new ForbiddenException();
        }
        if (Objects.equals(project.getBranch(), otherBranch)) {
            throw new ConflictException("project.merge.same.branches.message");
        }
        var repository = getBranchRepository(project);
        if (!repository.branchExists(otherBranch)) {
            throw new ConflictException("project.merge.branch.not.found.message", otherBranch);
        }
    }

    // Answering for the whole project at once needs an ACL query over all of its artefacts.
    @SuppressWarnings("java:S1134")
    private boolean hasMergePermission(RulesProject project) {
        // FIXME Potential performance spike: If the project contains a large number of artifacts, it may result in slower performance.
        for (AProjectArtefact artefact : project.getArtefacts()) {
            if (designRepositoryAclService.isGranted(artefact,
                    List.of(BasePermission.WRITE, BasePermission.DELETE, BasePermission.CREATE))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Refuses a merge into a branch where another user holds the project, or that has the other branch merged
     * already. Both can change while a merge waits for a thread, so a merge asks them again when it starts.
     */
    private static void validateTarget(UserWorkspace workspace,
                                       RulesProject project,
                                       BranchRepository repository,
                                       BranchPair branchPair) throws IOException {
        if (isLocked(workspace, project, repository, branchPair.target())) {
            throw new ConflictException("project.merge.branch.locked.message", branchPair.target());
        }
        if (repository.isMergedInto(branchPair.source(), branchPair.target())) {
            throw new ConflictException("project.branch.merge.not.mergeable.message");
        }
    }

    private BranchRepository getBranchRepository(RulesProject project) {
        var repository = project.getDesignRepository();
        while (repository instanceof RepositoryDelegate delegate) {
            repository = delegate.getOriginal();
        }
        if (repository.supports().branches()) {
            return (BranchRepository) repository;
        }
        throw new ConflictException("project.merge.repository.unsupported.message");
    }

    @Override
    public void validateMergeAllowed(RulesProject project, String otherBranch, MergeOpMode mode, boolean force) throws IOException {
        validateMerge(project, otherBranch);
        var repository = getBranchRepository(project);
        var branchPair = getBranchPair(currentBranch(project), otherBranch, mode);
        bypassService.requireBypassOrThrow(repository, branchPair.target(), project, force);
        validateTarget(getUserWorkspace(), project, repository, branchPair);
    }

    @Override
    public MergeResult merge(RulesProject project,
                             String currentBranch,
                             String otherBranch,
                             MergeOpMode mode,
                             UserWorkspace workspace,
                             WebStudio studio) throws IOException {
        var branchPair = getBranchPair(currentBranch, otherBranch, mode);
        var branchRepository = getBranchRepository(project);
        validateTarget(workspace, project, branchRepository, branchPair);
        var mergeResultBuilder = MergeResult.builder();
        try {
            var repositoryId = project.getDesignRepository().getId();
            var targetProjectsBefore = mergeChangesService.projectsBefore(repositoryId, branchPair.target());
            var author = workspace.getUser().getUserInfo();
            var outcome = mergedWorkbookFormatting.formatCommitted(project,
                    branchRepository,
                    branchRepository.forBranch(branchPair.target()).merge(branchPair.source(), author, null),
                    new MergedWorkbookFormatting.CommittedMerge(branchPair.source(),
                            branchPair.target(),
                            author,
                            studio));
            auditor.merged(project, branchPair.source(), branchPair.target(), false);
            auditor.bypassed(branchRepository, branchPair.target(), project.getBusinessName());
            // The merge is committed by now. An index that publishes it late is logged and leaves it a success:
            // reporting a failure would have the user merge again what is already merged — see EPBDS-16541. A cancel
            // that comes now can no longer undo the merge, so it does not cut the wait short either.
            var published = ProjectIndex.awaitBranchUninterruptibly(workspace.getDesignTimeRepository(),
                    branchRepository,
                    branchPair.target());
            // An index that has not published the merge would tell the projects of the branch as they were before it.
            if (published) {
                mergeResultBuilder.changes(mergeChangesService.changesOf(repositoryId,
                        branchPair.source(),
                        branchPair.target(),
                        outcome,
                        targetProjectsBefore));
            }
        } catch (MergeConflictException conflictEx) {
            log.warn("Merge conflict occurred while merging branch '{}' into branch '{}' for project '{}'",
                    branchPair.source(),
                    branchPair.target(),
                    project.getName());

            mergeResultBuilder.conflictInfo(MergeConflictInfo.builder()
                    .details(conflictEx.getDetails())
                    .project(project)
                    .mergeBranchFrom(branchPair.source())
                    .mergeBranchTo(branchPair.target())
                    .currentBranch(currentBranch)
                    .build());
        }
        return mergeResultBuilder.build();
    }

    @Lookup
    public UserWorkspace getUserWorkspace() {
        // Spring overrides this method with a lookup of the bean; the stub itself never runs.
        throw new UnsupportedOperationException("Overridden by the Spring @Lookup container");
    }

    private record BranchPair(String source, String target) {
    }

}
