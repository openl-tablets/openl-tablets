package org.openl.rules.rest.acl.service;

import java.util.Collection;

import org.springframework.security.acls.model.Permission;

import org.openl.rules.common.ProjectDescriptor;
import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.AProjectArtefact;
import org.openl.rules.webstudio.web.repository.DeploymentRequest;

public interface AclProjectsHelper {

    /**
     * Whether the current user has the permission on the project.
     *
     * <p>Delete is asked one level up: the permission to delete a project comes from the level that holds it, such as
     * its repository. Delete on the project itself deletes only what is inside the project. The owner of the project's
     * access list, its creator, is the exception: Delete on the project lets them delete it too.
     *
     * <p>No project is deleted while creating and deleting projects is not permitted. A read-only project is only read,
     * and a project of the workspace alone is the user's own.
     */
    boolean hasPermission(AProject project, Permission permission);

    /**
     * Whether the current user has the permission on a file or a folder of a project, or on the project itself.
     *
     * <p>Delete is asked one level up, as for a project: a file or a folder is deleted by the Delete permission on the
     * folder or the project holding it. The owner of an access list of the artefact itself is the exception and is
     * asked on the artefact. OpenL Studio creates no such list for a file or a folder; one may remain from an earlier
     * version.
     */
    boolean hasPermission(AProjectArtefact child, Permission permission);

    boolean hasCreateProjectPermission(String repoId);

    boolean hasCreateDeploymentPermission(String repoId);

    boolean hasPermission(Collection<ProjectDescriptor> projects, Permission permission);

    boolean hasPermission(DeploymentRequest deploymentRequest, Permission permission);

}
