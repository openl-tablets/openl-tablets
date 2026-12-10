package org.openl.security.acl;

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
import org.springframework.security.acls.domain.GrantedAuthoritySid;
import org.springframework.security.acls.domain.PrincipalSid;
import org.springframework.security.acls.model.Acl;
import org.springframework.security.acls.model.Sid;
import org.springframework.security.acls.model.SidRetrievalStrategy;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class GrantedAuthorityAclAuthorizationStrategyTest {

    private final Acl acl = mock(Acl.class);

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @ValueSource(ints = {CHANGE_OWNERSHIP, CHANGE_AUDITING, CHANGE_GENERAL})
    void letsAnAdministratorReachedThroughTheRoleHierarchyChangeAnyAcl(int changeType) {
        var strategy = strategy(sids(new PrincipalSid("john"), new GrantedAuthoritySid("ADMIN")),
                new SimpleGrantedAuthority("ADMIN"));
        signIn("john", "DEVELOPER");
        when(acl.getOwner()).thenReturn(new PrincipalSid("jane"));

        assertDoesNotThrow(() -> strategy.securityCheck(acl, changeType));
    }

    @ParameterizedTest
    @ValueSource(ints = {CHANGE_OWNERSHIP, CHANGE_AUDITING, CHANGE_GENERAL})
    void deniesAUserWhoIsNeitherAnAdministratorNorGrantedTheAcl(int changeType) {
        var strategy = strategy(sids(new PrincipalSid("john"), new GrantedAuthoritySid("DEVELOPER")),
                new SimpleGrantedAuthority("ADMIN"));
        signIn("john", "DEVELOPER");
        when(acl.getOwner()).thenReturn(new PrincipalSid("jane"));

        assertThrows(AccessDeniedException.class, () -> strategy.securityCheck(acl, changeType));
    }

    @Test
    void letsTheUserGrantedTheAclChangeIt() {
        var strategy = strategy(sids(new PrincipalSid("john")), new SimpleGrantedAuthority("ADMIN"));
        signIn("john", "DEVELOPER");
        when(acl.getOwner()).thenReturn(new PrincipalSid("jane"));
        when(acl.isGranted(any(), any(), anyBoolean())).thenReturn(true);

        assertDoesNotThrow(() -> strategy.securityCheck(acl, CHANGE_AUDITING));
    }

    @Test
    void letsTheOwnerChangeTheAclButNotItsAuditing() {
        var strategy = strategy(sids(new PrincipalSid("john")), new SimpleGrantedAuthority("ADMIN"));
        signIn("john", "DEVELOPER");
        when(acl.getOwner()).thenReturn(new PrincipalSid("john"));

        assertDoesNotThrow(() -> strategy.securityCheck(acl, CHANGE_GENERAL));
        assertDoesNotThrow(() -> strategy.securityCheck(acl, CHANGE_OWNERSHIP));
        assertThrows(AccessDeniedException.class, () -> strategy.securityCheck(acl, CHANGE_AUDITING));
    }

    @Test
    void requiresTheAuthorityOfEachKindOfChange() {
        var strategy = strategy(sids(new PrincipalSid("john"), new GrantedAuthoritySid("AUDITOR")),
                new SimpleGrantedAuthority("OWNER"),
                new SimpleGrantedAuthority("AUDITOR"),
                new SimpleGrantedAuthority("EDITOR"));
        signIn("john", "DEVELOPER");
        when(acl.getOwner()).thenReturn(new PrincipalSid("jane"));

        assertDoesNotThrow(() -> strategy.securityCheck(acl, CHANGE_AUDITING));
        assertThrows(AccessDeniedException.class, () -> strategy.securityCheck(acl, CHANGE_GENERAL));
        assertThrows(AccessDeniedException.class, () -> strategy.securityCheck(acl, CHANGE_OWNERSHIP));
    }

    @Test
    void refusesAnUnknownKindOfChange() {
        var strategy = strategy(sids(new PrincipalSid("john")), new SimpleGrantedAuthority("ADMIN"));
        signIn("john", "ADMIN");

        assertThrows(IllegalArgumentException.class, () -> strategy.securityCheck(acl, 42));
    }

    private static GrantedAuthorityAclAuthorizationStrategy strategy(SidRetrievalStrategy sids,
                                                                     SimpleGrantedAuthority... authorities) {
        var strategy = new GrantedAuthorityAclAuthorizationStrategy(authorities);
        strategy.setSidRetrievalStrategy(sids);
        return strategy;
    }

    private static SidRetrievalStrategy sids(Sid... sids) {
        var strategy = mock(SidRetrievalStrategy.class);
        when(strategy.getSids(any())).thenReturn(List.of(sids));
        return strategy;
    }

    private static void signIn(String user, String authority) {
        SecurityContextHolder.getContext()
                .setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user,
                        "",
                        List.of(new SimpleGrantedAuthority(authority))));
    }
}
