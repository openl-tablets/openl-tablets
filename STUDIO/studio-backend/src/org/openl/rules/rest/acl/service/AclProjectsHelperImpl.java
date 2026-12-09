package org.openl.rules.rest.acl.service;

import java.util.Collection;
import java.util.List;

import lombok.RequiredArgsConstructor;
import org.springframework.security.acls.domain.BasePermission;
import org.springframework.security.acls.model.Permission;

import org.openl.rules.common.ProjectDescriptor;
import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.project.abstraction.AProjectArtefact;
import org.openl.rules.project.abstraction.UserWorkspaceProject;
import org.openl.rules.webstudio.web.repository.DeploymentRequest;
import org.openl.security.acl.repository.RepositoryAclServiceProvider;
import org.openl.util.CollectionUtils;

@RequiredArgsConstructor
public class AclProjectsHelperImpl implements AclProjectsHelper {

    private final RepositoryAclServiceProvider aclServiceProvider;
    private final boolean allowProjectCreateDelete;

    @Override
    public boolean hasPermission(AProject project, Permission permission) {
        if (project instanceof UserWorkspaceProject workspaceProject && workspaceProject.isReadOnly()) {
            // A read-only project is read by everyone who reaches it, and changed by nobody
            return permission.getMask() == BasePermission.READ.getMask();
        }
        if (project instanceof UserWorkspaceProject workspaceProject && workspaceProject.isLocalOnly()) {
            // its local project, no need to check permissions
            return true;
        }
        var aclService = aclServiceProvider.getDesignRepoAclService();
        if (permission.getMask() == BasePermission.DELETE.getMask()) {
            if (!allowProjectCreateDelete) {
                return false;
            }
            // Deleting a project takes Delete on the level holding it: Delete on the project deletes only its content.
            // Its creator, who owns its access list, deletes it with Delete on the project itself. Intended.
            var useParentStrategy = !aclService.isOwner(project);
            return aclService.isGranted(project, useParentStrategy, BasePermission.DELETE);
        }
        return aclService.isGranted(project, List.of(permission));
    }

    @Override
    public boolean hasPermission(AProjectArtefact child, Permission permission) {
        if (child instanceof AProject project) {
            return hasPermission(project, permission);
        }
        var aclService = aclServiceProvider.getDesignRepoAclService();
        // Deleting a file or a folder takes Delete on what holds it. The owner of an access list of the artefact itself
        // is asked on the artefact. Intended: see AclProjectsHelper.
        var useParentStrategy = permission.getMask() == BasePermission.DELETE.getMask() && !aclService.isOwner(child);
        return aclService.isGranted(child, useParentStrategy, permission);
    }

    @Override
    public boolean hasCreateProjectPermission(String repoId) {
        if (!allowProjectCreateDelete) {
            return false;
        }
        var aclService = aclServiceProvider.getDesignRepoAclService();
        return aclService.isGranted(repoId, null, List.of(BasePermission.CREATE));
    }

    @Override
    public boolean hasCreateDeploymentPermission(String repoId) {
        var productionAclService = aclServiceProvider.getProdRepoAclService();
        return productionAclService.isGranted(repoId, null, List.of(BasePermission.CREATE));
    }

    @Override
    public boolean hasPermission(DeploymentRequest deploymentRequest, Permission permission) {
        var productionAclService = aclServiceProvider.getProdRepoAclService();
        var granted = productionAclService.isGranted(deploymentRequest.productionRepositoryId(), deploymentRequest.name(), List.of(permission));
        return granted && canReadAnyProject(deploymentRequest.projectDescriptors());
    }

    /** Whether the current user can read at least one of the projects, or there are none. */
    private boolean canReadAnyProject(Collection<ProjectDescriptor> projects) {
        var aclService = aclServiceProvider.getDesignRepoAclService();
        return CollectionUtils.isEmpty(projects) || projects.stream()
                .anyMatch(pd -> aclService.isGranted(pd.repositoryId(), pd.path(), List.of(BasePermission.READ)));
    }
}
