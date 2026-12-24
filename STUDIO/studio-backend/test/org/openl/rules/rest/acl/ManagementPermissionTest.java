package org.openl.rules.rest.acl;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.acls.model.Permission;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.parameters.P;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import org.openl.rules.project.abstraction.AProject;
import org.openl.rules.rest.acl.model.AclRepositoryId;
import org.openl.rules.rest.acl.service.AclProjectsHelper;
import org.openl.rules.rest.acl.service.AclRepositoriesHelper;
import org.openl.rules.security.Privileges;
import org.openl.rules.security.SimpleGroup;
import org.openl.studio.security.AuthorizationExpressions;
import org.openl.studio.security.MethodSecurityConfig;
import org.openl.studio.security.pat.model.PatAuthenticationToken;

/**
 * Who may manage the access rights of a project and of a repository.
 *
 * @author Yury Molchan
 */
@SpringJUnitConfig(ManagementPermissionTest.Config.class)
class ManagementPermissionTest {

    private static final List<GrantedAuthority> ADMIN = List.of(Privileges.ADMIN);
    private static final List<GrantedAuthority> ADMIN_BY_GROUP = List
            .of(new SimpleGroup("Administrators", List.of(Privileges.ADMIN)));
    private static final List<GrantedAuthority> USER = List.of();

    @Autowired
    private Endpoints endpoints;
    @Autowired
    private AclProjectsHelper aclProjectsHelper;
    @Autowired
    private AclRepositoriesHelper aclRepositoriesHelper;

    @BeforeEach
    void resetHelpers() {
        reset(aclProjectsHelper, aclRepositoriesHelper);
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void administratorManages() {
        signIn(new UsernamePasswordAuthenticationToken("admin", "", ADMIN));

        assertDoesNotThrow(() -> endpoints.project(mock(AProject.class)));
        assertDoesNotThrow(() -> endpoints.repository(mock(AclRepositoryId.class)));
    }

    /** The access rights answer every permission to an administrator, so the token is refused before they are asked. */
    @Test
    void tokenOfAdministratorIsRefused() {
        grantAdministration();
        signIn(new PatAuthenticationToken("admin", "", ADMIN, "id"));

        assertThrows(AccessDeniedException.class, () -> endpoints.project(mock(AProject.class)));
        assertThrows(AccessDeniedException.class, () -> endpoints.repository(mock(AclRepositoryId.class)));
    }

    @Test
    void tokenOfAdministratorByGroupIsRefused() {
        grantAdministration();
        signIn(new PatAuthenticationToken("admin", "", ADMIN_BY_GROUP, "id"));

        assertThrows(AccessDeniedException.class, () -> endpoints.project(mock(AProject.class)));
        assertThrows(AccessDeniedException.class, () -> endpoints.repository(mock(AclRepositoryId.class)));
    }

    @Test
    void tokenOfManagerManages() {
        grantAdministration();
        signIn(new PatAuthenticationToken("manager", "", USER, "id"));

        assertDoesNotThrow(() -> endpoints.project(mock(AProject.class)));
        assertDoesNotThrow(() -> endpoints.repository(mock(AclRepositoryId.class)));
    }

    @Test
    void userWithoutPermissionIsRefused() {
        signIn(new UsernamePasswordAuthenticationToken("user", "", USER));

        assertThrows(AccessDeniedException.class, () -> endpoints.project(mock(AProject.class)));
        assertThrows(AccessDeniedException.class, () -> endpoints.repository(mock(AclRepositoryId.class)));
    }

    private void grantAdministration() {
        when(aclProjectsHelper.hasPermission(any(AProject.class), any(Permission.class))).thenReturn(true);
        when(aclRepositoriesHelper.hasPermission(any(AclRepositoryId.class), any(Permission.class))).thenReturn(true);
    }

    private static void signIn(Authentication authentication) {
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    static class Endpoints {

        @ProjectManagementPermission
        void project(@P("project") AProject project) {
            // Only the permission is tested
        }

        @RepositoryManagementPermission
        void repository(@P("aclRepoId") AclRepositoryId aclRepoId) {
            // Only the permission is tested
        }
    }

    @Configuration
    @Import(MethodSecurityConfig.class)
    static class Config {

        @Bean
        Endpoints endpoints() {
            return new Endpoints();
        }

        @Bean
        AuthorizationExpressions authz() {
            return new AuthorizationExpressions();
        }

        @Bean
        AclProjectsHelper aclProjectsHelper() {
            return mock(AclProjectsHelper.class);
        }

        @Bean
        AclRepositoriesHelper aclRepositoriesHelper() {
            return mock(AclRepositoriesHelper.class);
        }
    }
}
