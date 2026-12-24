package org.openl.security.acl.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.acls.domain.AclAuthorizationStrategy.CHANGE_AUDITING;
import static org.springframework.security.acls.domain.AclAuthorizationStrategy.CHANGE_GENERAL;
import static org.springframework.security.acls.domain.AclAuthorizationStrategy.CHANGE_OWNERSHIP;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.acls.domain.AclAuthorizationStrategy;
import org.springframework.security.acls.domain.PrincipalSid;
import org.springframework.security.acls.model.Acl;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import org.openl.rules.security.SimpleGroup;
import org.openl.studio.security.RoleHierarchyImpl;

/**
 * Checks who may change an ACL by the strategy that {@link EnabledAclConfiguration} declares.
 *
 * @author Yury Molchan
 */
class AclAuthorizationStrategyTest {

    private static final GrantedAuthority ADMIN = new SimpleGrantedAuthority("ADMIN");
    private static final GrantedAuthority DEVELOPER = new SimpleGrantedAuthority("DEVELOPER");

    private final Acl acl = mock(Acl.class);
    private final AclAuthorizationStrategy strategy = strategy();

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @ValueSource(ints = {CHANGE_OWNERSHIP, CHANGE_AUDITING, CHANGE_GENERAL})
    void letsAnAdministratorChangeAnyAcl(int changeType) {
        signIn("john", ADMIN);
        when(acl.getOwner()).thenReturn(new PrincipalSid("jane"));

        assertDoesNotThrow(() -> strategy.securityCheck(acl, changeType));
    }

    @ParameterizedTest
    @ValueSource(ints = {CHANGE_OWNERSHIP, CHANGE_AUDITING, CHANGE_GENERAL})
    void letsAnAdministratorReachedThroughTheRoleHierarchyChangeAnyAcl(int changeType) {
        signIn("john", new SimpleGroup("Administrators", List.of(ADMIN)));
        when(acl.getOwner()).thenReturn(new PrincipalSid("jane"));

        assertDoesNotThrow(() -> strategy.securityCheck(acl, changeType));
    }

    @ParameterizedTest
    @ValueSource(ints = {CHANGE_OWNERSHIP, CHANGE_AUDITING, CHANGE_GENERAL})
    void deniesAUserWhoIsNeitherAnAdministratorNorGrantedTheAcl(int changeType) {
        signIn("john", new SimpleGroup("Developers", List.of(DEVELOPER)));
        when(acl.getOwner()).thenReturn(new PrincipalSid("jane"));

        assertThrows(AccessDeniedException.class, () -> strategy.securityCheck(acl, changeType));
    }

    @ParameterizedTest
    @ValueSource(ints = {CHANGE_OWNERSHIP, CHANGE_AUDITING, CHANGE_GENERAL})
    void deniesAChangeWithNobodySignedIn(int changeType) {
        when(acl.getOwner()).thenReturn(new PrincipalSid("jane"));

        assertThrows(AccessDeniedException.class, () -> strategy.securityCheck(acl, changeType));
    }

    @Test
    void letsTheUserGrantedTheAclChangeIt() {
        signIn("john", DEVELOPER);
        when(acl.getOwner()).thenReturn(new PrincipalSid("jane"));
        when(acl.isGranted(any(), any(), anyBoolean())).thenReturn(true);

        assertDoesNotThrow(() -> strategy.securityCheck(acl, CHANGE_AUDITING));
    }

    @Test
    void letsTheOwnerChangeTheAclButNotItsAuditing() {
        signIn("john", DEVELOPER);
        when(acl.getOwner()).thenReturn(new PrincipalSid("john"));

        assertDoesNotThrow(() -> strategy.securityCheck(acl, CHANGE_GENERAL));
        assertDoesNotThrow(() -> strategy.securityCheck(acl, CHANGE_OWNERSHIP));
        assertThrows(AccessDeniedException.class, () -> strategy.securityCheck(acl, CHANGE_AUDITING));
    }

    private static AclAuthorizationStrategy strategy() {
        var configuration = new EnabledAclConfiguration();
        var roleHierarchy = new RoleHierarchyImpl();
        return configuration.aclAuthorizationStrategy(configuration.sidRetrievalStrategy(roleHierarchy), roleHierarchy);
    }

    private static void signIn(String user, GrantedAuthority authority) {
        SecurityContextHolder.getContext()
                .setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, "", List.of(authority)));
    }
}
