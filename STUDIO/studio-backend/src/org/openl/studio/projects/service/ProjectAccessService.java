package org.openl.studio.projects.service;

import static org.openl.studio.common.access.Capabilities.flag;

import java.util.function.BooleanSupplier;

import lombok.RequiredArgsConstructor;
import org.springframework.security.acls.domain.BasePermission;
import org.springframework.security.acls.model.Permission;
import org.springframework.stereotype.Service;

import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.project.abstraction.UserWorkspaceProject;
import org.openl.rules.rest.acl.service.AclProjectsHelper;
import org.openl.rules.workspace.dtr.DesignTimeRepository;
import org.openl.studio.common.access.Capabilities;
import org.openl.studio.projects.model.ProjectCapabilities;
import org.openl.studio.projects.validator.ProjectStateValidator;
import org.openl.studio.repositories.service.DeploymentRepositoryService;
import org.openl.studio.repositories.service.DesignTimeRepositoryService;

/**
 * Computes the current user's capabilities on a project for UI action gating.
 *
 * <p>Each capability is the conjunction of an effective permission — probed through
 * {@link AclProjectsHelper}, which honours ACL inheritance, the administrator override, local-only
 * projects and the configuration properties that can disable an operation — and the project state,
 * evaluated by {@link ProjectStateValidator}, the same validator the operations enforce with.
 *
 * <p>The result is advisory: it lets the UI show or hide controls. Every operation is still enforced
 * server-side. A capability that is not granted is {@code null} (omitted) rather than {@code false}.
 */
@Service
@RequiredArgsConstructor
public class ProjectAccessService {

    private final AclProjectsHelper aclProjectsHelper;
    private final ProjectStateValidator projectStateValidator;
    private final DeploymentRepositoryService deploymentRepositoryService;
    private final DesignTimeRepositoryService designTimeRepositoryService;
    private final ProjectListingContext listingContext;
    private final DesignTimeRepository designTimeRepository;

    public ProjectCapabilities computeCapabilities(AProject project) {
        if (!(project instanceof UserWorkspaceProject workspaceProject)) {
            return ProjectCapabilities.builder().build();
        }
        // Each permission is asked at most once, and only where the project state leaves the answer open.
        var read = permission(project, BasePermission.READ);
        var write = permission(project, BasePermission.WRITE);
        var delete = permission(project, BasePermission.DELETE);
        var administer = permission(project, BasePermission.ADMINISTRATION);

        var localOnly = workspaceProject.isLocalOnly();
        // A local-only project is itself the working copy, so it is always editable; a committed project
        // must be opened for editing first. canModify folds in the branch-protection and lock state.
        var editable = projectStateValidator.canModify(workspaceProject)
                && (localOnly || workspaceProject.isOpenedForEditing());
        // A local project has no shared revision history. A non-versioned repository has only the current state.
        var versioned = !localOnly && workspaceProject.getDesignRepository().supports().versions();
        var readShared = !localOnly && read.getAsBoolean();
        return ProjectCapabilities.builder()
                .project(Capabilities.builder()
                        .canWrite(flag(editable && write.getAsBoolean()))
                        .canDelete(flag(projectStateValidator.canDelete(workspaceProject) && delete.getAsBoolean()))
                        .build())
                .canOpen(flag(projectStateValidator.canOpen(workspaceProject) && read.getAsBoolean()))
                .canClose(flag(projectStateValidator.canClose(workspaceProject)))
                .canSave(flag(projectStateValidator.canSave(workspaceProject) && write.getAsBoolean()))
                .canUnlock(flag(canUnlock(workspaceProject, administer)))
                .canDeploy(flag(canDeploy(workspaceProject)))
                .canCompare(flag(readShared))
                .canViewHistory(flag(versioned && readShared))
                .canManage(flag(!localOnly && administer.getAsBoolean()))
                // Copy creates a new project in a repository the user picks, so it mirrors the copy dialog's
                // repository list — not just the source repository.
                .canCopy(flag(!localOnly && canCreateSomewhere()))
                .canManageBranches(flag(!localOnly && canBranch(workspaceProject, write)))
                // A merge writes over the working copy, so a project carrying changes of its own cannot take
                // one until they are saved — the same rule the merge itself is refused by.
                .canMerge(flag(canMerge(workspaceProject, write)))
                .canDeleteBranch(flag(canDeleteBranch(workspaceProject, write, delete)))
                // A local project is its own working copy and nobody else's, so it is always exported; an
                // archive is also its only way into a Design repository.
                .canExport(flag(localOnly || readShared))
                .build();
    }

    /**
     * A permission of the current user on the project, asked when it is first read and remembered after.
     *
     * <p>A permission reaches the ACL database while the project state it is weighed against is at hand,
     * so a capability tests the state first and asks for the permission only when the answer still depends
     * on it. Several capabilities weigh the same permission, and it is asked once for all of them.
     */
    private BooleanSupplier permission(AProject project, Permission permission) {
        return new Probe(() -> aclProjectsHelper.hasPermission(project, permission));
    }

    /** A permission answered at most once, and only if it is asked at all. */
    private static final class Probe implements BooleanSupplier {

        private final BooleanSupplier ask;
        private Boolean granted;

        private Probe(BooleanSupplier ask) {
            this.ask = ask;
        }

        @Override
        public boolean getAsBoolean() {
            if (granted == null) {
                granted = ask.getAsBoolean();
            }
            return granted;
        }
    }

    /** Whether a project may be created in any repository at all — the target list a copy picks from. */
    private boolean canCreateSomewhere() {
        return listingContext.canCreateInAnyRepository(designTimeRepositoryService::canCreateInAnyRepository);
    }

    /**
     * Whether branches of this project may be managed. Branching is governed by write access to the project
     * itself, not by the permission to create a project, so a user who may not create projects can still
     * branch. No role on the repository is needed. The same permission, the branch protection and the base-branch
     * rule are enforced when the operation runs.
     */
    private boolean canBranch(UserWorkspaceProject project, BooleanSupplier write) {
        return project.isSupportsBranches() && write.getAsBoolean();
    }

    /** Whether the lock another user holds on the project can be taken off. */
    private static boolean canUnlock(UserWorkspaceProject project, BooleanSupplier administer) {
        return project.isLocked() && !project.isLockedByMe() && administer.getAsBoolean();
    }

    /**
     * Whether the project can be deployed. A local project cannot, but a read-only project, downloaded from the Maven
     * repository, has no design repository either and is deployed.
     */
    private boolean canDeploy(UserWorkspaceProject project) {
        return (!project.isLocalOnly() || project.isReadOnly())
                && projectStateValidator.canDeploy(project)
                && listingContext.canDeployToAnyRepository(deploymentRepositoryService::canDeployToAnyRepository);
    }

    /**
     * Whether another branch can be merged into the one the project sits on.
     *
     * <p>Only what the project itself says is weighed — a repository with branches, a project that is not
     * local, nothing of its own left unsaved. Which branches there are to merge from is read by the dialog
     * that offers them, not by every project of a list.
     */
    private boolean canMerge(UserWorkspaceProject project, BooleanSupplier write) {
        return project instanceof RulesProject rulesProject
                && projectStateValidator.canTakeMerge(rulesProject)
                && write.getAsBoolean();
    }

    /**
     * Whether the branch the project sits on can be deleted. The base branch and a protected branch without the
     * bypass right are refused when the deletion runs, so the action is not offered for them either. Deleting the
     * only branch that holds the project deletes the project, which takes the right to delete a project rather
     * than the right to manage branches.
     *
     * <p>A user without a role on the repository can delete a branch only if this user can write to all its unmerged
     * changes. This method does not check the changes, because a list of projects asks it for each project. The
     * deletion checks them.
     */
    private boolean canDeleteBranch(UserWorkspaceProject project, BooleanSupplier write, BooleanSupplier delete) {
        if (!(project instanceof RulesProject rulesProject)
                || !projectStateValidator.canDeleteBranch(rulesProject)
                || !write.getAsBoolean()) {
            return false;
        }
        // Deleting the last branch deletes the project, and only then does the right to delete one matter.
        return !designTimeRepository.isLastProjectBranch(rulesProject.getDesignRepository().getId(),
                rulesProject.getDesignProjectName(),
                rulesProject.getBranch()) || delete.getAsBoolean();
    }
}
