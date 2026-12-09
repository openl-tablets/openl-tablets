package org.openl.rules.rest.acl.service;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Stream;

import lombok.RequiredArgsConstructor;
import org.springframework.integration.support.locks.LockRegistry;
import org.springframework.security.acls.domain.GrantedAuthoritySid;
import org.springframework.security.acls.domain.PrincipalSid;
import org.springframework.security.acls.model.Permission;
import org.springframework.security.acls.model.Sid;
import org.springframework.transaction.support.TransactionTemplate;

import org.openl.rules.common.ProjectException;
import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.rest.acl.model.AclResourceAccess;
import org.openl.rules.rest.acl.model.BulkAclOverwriteRequest;
import org.openl.rules.rest.acl.service.AclRoleAuditor.Place;
import org.openl.rules.webstudio.security.SecureDeploymentRepositoryService;
import org.openl.rules.webstudio.security.SecureDesignTimeRepository;
import org.openl.rules.webstudio.service.GroupManagementService;
import org.openl.rules.webstudio.service.UserManagementService;
import org.openl.rules.webstudio.web.admin.RepositoryConfiguration;
import org.openl.security.acl.JdbcSidManagingAclService;
import org.openl.security.acl.repository.AclRepositoryType;
import org.openl.security.acl.repository.RepositoryAclServiceProvider;

@RequiredArgsConstructor
public class BulkAclOverwriteService {


    private static final String LOCK_NAME = "bulk-acl-overwrite-lock";

    private final UserManagementService userManagementService;
    private final GroupManagementService groupManagementService;
    private final RepositoryAclServiceProvider aclServiceProvider;
    private final LockRegistry lockRegistry;
    private final TransactionTemplate txTemplate;
    private final SecureDesignTimeRepository designTimeRepository;
    private final SecureDeploymentRepositoryService deploymentRepositoryService;
    private final JdbcSidManagingAclService aclService;
    private final AclRoleAuditor aclRoleAuditor;

    /**
     * Overwrites ACL entries for multiple resources.
     *
     * @param request the bulk ACL overwrite request containing resource access configurations
     */
    public void process(BulkAclOverwriteRequest request) {
        var lock = lockRegistry.obtain(LOCK_NAME);
        var lockAcquired = false;
        try {
            lockAcquired = lock.tryLock(30, TimeUnit.SECONDS);
            if (!lockAcquired) {
                throw new IllegalStateException("Cannot acquire lock for bulk ACL overwrite");
            }
            // transaction must be started after lock is acquired
            processInTransaction(request);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Bulk ACL overwrite was interrupted", e);
        } finally {
            if (lockAcquired) {
                lock.unlock();
            }
        }
    }

    private void processInTransaction(BulkAclOverwriteRequest request) {
        txTemplate.executeWithoutResult(status -> {
            var projects = designTimeRepository.getProjects();
            var places = placesOf(projects);
            var before = new LinkedHashMap<Place, Map<Sid, String>>();
            places.forEach((place, permissions) -> before.put(place, AclRoleAuditor.rolesOf(permissions.get())));

            syncGroups(request.getGroups());
            syncUsers(request.getUsers());
            syncRepositoryRootsPermissions(request.getResources());
            syncRepositoriesPermissions(request.getResources());
            syncProjectPermissions(projects, request.getResources());

            places.forEach((place, permissions) -> aclRoleAuditor
                    .announce(place, before.get(place), AclRoleAuditor.rolesOf(permissions.get())));
        });
    }

    /**
     * The places the overwrite gives roles on, each with the way to read the permissions held there.
     */
    private Map<Place, Supplier<Map<Sid, List<Permission>>>> placesOf(Collection<? extends AProject> projects) {
        var designRepoAclService = aclServiceProvider.getDesignRepoAclService();
        var prodRepoAclService = aclServiceProvider.getProdRepoAclService();
        var places = new LinkedHashMap<Place, Supplier<Map<Sid, List<Permission>>>>();
        places.put(Place.root(AclRepositoryType.DESIGN), designRepoAclService::listRootPermissions);
        places.put(Place.root(AclRepositoryType.PROD), prodRepoAclService::listRootPermissions);
        designTimeRepository.getRepositories().forEach(repo -> places.put(
                Place.repository(AclRepositoryType.DESIGN, repo.getId()),
                () -> designRepoAclService.listPermissions(repo.getId(), null)));
        deploymentRepositoryService.getRepositories().forEach(repo -> places.put(
                Place.repository(AclRepositoryType.PROD, repo.getId()),
                () -> prodRepoAclService.listPermissions(repo.getId(), null)));
        projects.forEach(project -> places.put(Place.project(project),
                () -> designRepoAclService.listPermissions(project)));
        return places;
    }

    private void syncGroups(Set<String> groupNames) {
        var existingGroupNames = groupManagementService.getGroupNames();

        // Create a new group for each name in groupNames that does not already exist
        groupNames.stream()
                .filter(groupName -> !existingGroupNames.contains(groupName))
                .forEach(groupName -> groupManagementService.addGroup(groupName, null));

        // Delete sids from ACL that are in existingGroupNames but not in groupNames
        existingGroupNames.stream()
                .filter(groupName -> !groupNames.contains(groupName))
                .forEach(toDelete -> aclService.deleteSid(new GrantedAuthoritySid(toDelete)));
    }

    private void syncUsers(Set<String> userNames) {
        var existingUserNames = userManagementService.getUserNames();

        // Delete users that are in the database but not in the provided set
        existingUserNames.stream()
                .filter(user -> !userNames.contains(user))
                .map(PrincipalSid::new)
                .forEach(aclService::deleteSid);
    }

    private void syncRepositoryRootsPermissions(List<AclResourceAccess> resourceAccesses) {
        // Delete all permissions first
        aclServiceProvider.getDesignRepoAclService().removeRootPermissions();
        aclServiceProvider.getProdRepoAclService().removeRootPermissions();

        // Add permissions for repository roots
        for (var resourceAccess : resourceAccesses) {
            var ref = resourceAccess.getResourceRef();
            if (!ref.isRepositoryRoot()) {
                continue;
            }
            var repoAclService = aclServiceProvider.getAclService(ref.getRepositoryType().getType());
            Stream.ofNullable(resourceAccess.getAces())
                    .flatMap(Collection::stream)
                    .forEach(ace -> {
                        var sid = ace.getSub().toSid();
                        repoAclService.addRootPermissions(sid, ace.getRole().getCumulativePermission());
                    });
        }
    }

    private void syncRepositoriesPermissions(List<AclResourceAccess> resourceAccesses) {
        // Delete all permissions first
        designTimeRepository.getRepositories().stream()
                .map(Repository::getId)
                .forEach(repoId -> {
                    var designRepoAclService = aclServiceProvider.getDesignRepoAclService();
                    designRepoAclService.removePermissions(repoId, null);
                });

        deploymentRepositoryService.getRepositories().stream()
                .map(RepositoryConfiguration::getId)
                .forEach(repoId -> {
                    var prodRepoAclService = aclServiceProvider.getProdRepoAclService();
                    prodRepoAclService.removePermissions(repoId, null);
                });

        // Add permissions for repositories
        for (var resourceAccess : resourceAccesses) {
            var ref = resourceAccess.getResourceRef();
            if (!ref.isRepository()) {
                continue;
            }
            var repoAclService = aclServiceProvider.getAclService(ref.getRepositoryType().getType());
            Stream.ofNullable(resourceAccess.getAces())
                    .flatMap(Collection::stream)
                    .forEach(ace -> {
                        var sid = ace.getSub().toSid();
                        repoAclService.addPermissions(ref.getRepositoryId(), null, sid,
                                ace.getRole().getCumulativePermission());
                    });
        }
    }

    private void syncProjectPermissions(Collection<? extends AProject> projects,
                                        List<AclResourceAccess> resourceAccesses) {
        // Delete all permissions first
        var designRepoAclService = aclServiceProvider.getDesignRepoAclService();
        projects.forEach(designRepoAclService::removePermissions);

        // Add permissions for repositories
        for (var resourceAccess : resourceAccesses) {
            var ref = resourceAccess.getResourceRef();
            if (!ref.isProject()) {
                continue;
            }
            try {
                var project = designTimeRepository.getProject(ref.getRepositoryId(), ref.getProjectName());
                Stream.ofNullable(resourceAccess.getAces())
                        .flatMap(Collection::stream)
                        .forEach(ace -> {
                            var sid = ace.getSub().toSid();
                            designRepoAclService.addPermissions(project, sid, ace.getRole().getCumulativePermission());
                        });
            } catch (ProjectException ignored) {
                // a project that is missing or not readable gets no permissions
            }
        }
    }

}
