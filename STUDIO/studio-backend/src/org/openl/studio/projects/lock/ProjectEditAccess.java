package org.openl.studio.projects.lock;

import java.util.List;

import org.jspecify.annotations.NullMarked;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.security.acls.domain.BasePermission;
import org.springframework.security.acls.model.Permission;
import org.springframework.stereotype.Component;

import org.openl.rules.lock.LockInfo;
import org.openl.rules.project.abstraction.RulesProject;
import org.openl.security.acl.repository.RepositoryAclService;
import org.openl.studio.common.exception.ConflictException;
import org.openl.studio.common.exception.ForbiddenException;
import org.openl.studio.projects.validator.ModifyRestrictedException;
import org.openl.studio.projects.validator.ModifyRestriction;
import org.openl.util.StringUtils;

/**
 * Tells whether the caller may edit a project now.
 *
 * <p>An edit asks before it takes the turn of the project. A refused edit waits for nothing and stops nothing in
 * another project.
 */
@Component
@NullMarked
public class ProjectEditAccess {

    private static final List<Permission> WRITE = List.of(BasePermission.WRITE);

    private final RepositoryAclService designRepositoryAclService;

    public ProjectEditAccess(
            @Lazy @Qualifier("designRepositoryAclService") RepositoryAclService designRepositoryAclService) {
        this.designRepositoryAclService = designRepositoryAclService;
    }

    /**
     * Refuses a caller who may not write the project, and a project that another user holds. A read-only project is
     * written by nobody.
     */
    public void requireMayEdit(RulesProject project) {
        requireNotReadOnly(project);
        if (!designRepositoryAclService.isGranted(project, WRITE)) {
            throw new ForbiddenException("default.message");
        }
        requireStillEditable(project);
    }

    /**
     * Refuses a project that became read-only, or that another user took, since {@link #requireMayEdit} let the caller
     * in. The rights are not asked again: they belong to the project, whatever branch it is on.
     *
     * @return the lock of the project: free, or held by the caller
     */
    static LockInfo requireStillEditable(RulesProject project) {
        requireNotReadOnly(project);
        var lock = project.getLockInfo();
        if (lock.isLocked() && !project.isLockedByMe(lock)) {
            throw heldByAnother(lock);
        }
        return lock;
    }

    private static void requireNotReadOnly(RulesProject project) {
        if (project.isReadOnly()) {
            throw new ModifyRestrictedException(project, ModifyRestriction.READ_ONLY);
        }
    }

    /**
     * Says who is holding the project, as the conflict the API documents rather than as a fault of this request.
     *
     * <p>A caller told only that the Studio broke has nothing to do but retry into the same wall, while one told
     * who is editing knows whom to wait for.
     */
    static ConflictException heldByAnother(LockInfo lock) {
        var lockedBy = lock.getLockedBy();
        return StringUtils.isBlank(lockedBy)
                ? new ConflictException("project.locked.message")
                : new ConflictException("project.locked.by.message", lockedBy);
    }
}
