package org.openl.studio.projects.validator;

import java.util.Optional;

import org.openl.rules.project.abstraction.RulesProject;
import org.openl.rules.project.abstraction.UserWorkspaceProject;

/**
 * Project state validator
 */
public interface ProjectStateValidator {

    /**
     * Checks whether a modified project can be committed to its Design repository.
     *
     * <p>A project that exists only in the local workspace has no Design repository revision to save.
     * It must be imported instead.
     *
     * @return {@code true} when the project can be saved
     */
    boolean canSave(UserWorkspaceProject project);

    /**
     * Check if project can be modified
     *
     * @return true or false
     */
    boolean canModify(UserWorkspaceProject project);

    /**
     * Why the current user cannot modify the project now.
     *
     * <p>A protected branch is named first, then a lock. A project that exists only in the local workspace is
     * never restricted by a lock.
     *
     * @return the restriction, empty when {@link #canModify(UserWorkspaceProject)} allows the project to be modified
     */
    Optional<ModifyRestriction> modifyRestriction(UserWorkspaceProject project);

    /**
     * Check if project can be closed
     *
     * @return true or false
     */
    boolean canClose(UserWorkspaceProject project);

    /**
     * Check if project can be opened
     *
     * @return true or false
     */
    boolean canOpen(UserWorkspaceProject project);

    /**
     * Check if project can be deployed
     *
     * @return true or false
     */
    boolean canDeploy(UserWorkspaceProject project);

    /**
     * Check if project can be deleted
     *
     * @return true or false
     */
    boolean canDelete(UserWorkspaceProject project);

    /**
     * Check if project can be merged
     *
     * @return true or false
     */
    boolean canMerge(RulesProject project);

    /**
     * Whether the project's own state lets another branch be merged into the one it sits on.
     *
     * <p>Says nothing about a branch to merge from: it answers what the project itself allows — a
     * repository with branches, a project that is not local, and no changes of its own waiting to be
     * saved, since a merge writes over the working copy.
     *
     * @return true or false
     */
    boolean canTakeMerge(RulesProject project);

    /**
     * Check if the branch the project sits on can be deleted.
     *
     * <p>The repository base branch never can, and a protected branch needs the right to bypass branch
     * protection. Whether the deletion also removes the project is a separate question, answered by
     * the design-time repository.
     *
     * @return true or false
     */
    boolean canDeleteBranch(RulesProject project);

}
