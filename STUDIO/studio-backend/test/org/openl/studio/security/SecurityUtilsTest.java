package org.openl.studio.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import org.openl.rules.security.SimpleGroup;

class SecurityUtilsTest {

    @Test
    void findsAnAuthorityTheUserHolds() {
        var user = user(new SimpleGrantedAuthority("Viewers"), new SimpleGrantedAuthority("ADMIN"));

        assertTrue(SecurityUtils.hasAuthority(user, "ADMIN"));
        assertTrue(SecurityUtils.hasAuthority(user, "Viewers"));
        assertFalse(SecurityUtils.hasAuthority(user, "Testers"));
    }

    @Test
    void findsAnAuthorityTheUserReachesThroughNestedGroups() {
        var admins = new SimpleGroup("Administrators", List.of(new SimpleGrantedAuthority("ADMIN")));
        var developers = new SimpleGroup("Developers", List.of(admins));
        var user = user(developers);

        assertTrue(SecurityUtils.hasAuthority(user, "ADMIN"));
        assertTrue(SecurityUtils.hasAuthority(user, "Administrators"));
        assertTrue(SecurityUtils.hasAuthority(user, "Developers"));
        assertFalse(SecurityUtils.hasAuthority(user, "Testers"));
    }

    @Test
    void findsNoAuthorityWithoutAUserOrAnAuthority() {
        assertFalse(SecurityUtils.hasAuthority(null, "ADMIN"));
        assertFalse(SecurityUtils.hasAuthority(user(new SimpleGrantedAuthority("ADMIN")), null));
    }

    private static Authentication user(GrantedAuthority... authorities) {
        return UsernamePasswordAuthenticationToken.authenticated("john", "", List.of(authorities));
    }
}
