package org.openl.rules.rest.acl;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.security.access.prepost.PreAuthorize;

/**
 * Marks a method that manages the access rights of a repository.
 * <p>
 * An administrator is allowed, and so is a user who holds the ADMINISTRATION permission on the repository.
 * <p>
 * A personal access token of an administrator is refused, as {@link org.openl.studio.security.AdminPrivilege}
 * refuses it. A token of a user who is no administrator is allowed by the permission of that user.
 *
 * @see PreAuthorize
 * @see org.openl.rules.rest.acl.service.AclRepositoriesHelper
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@PreAuthorize("""
        hasAuthority(T(org.openl.rules.security.Privileges).ADMIN.getAuthority())
            ? @authz.isNotPat(authentication)
            : @aclRepositoriesHelper.hasPermission(#aclRepoId, \
                T(org.springframework.security.acls.domain.BasePermission).ADMINISTRATION)
        """)
public @interface RepositoryManagementPermission {
}
