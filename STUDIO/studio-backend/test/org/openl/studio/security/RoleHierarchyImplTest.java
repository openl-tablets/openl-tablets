package org.openl.studio.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import org.openl.rules.security.SimpleGroup;

class RoleHierarchyImplTest {

    private final RoleHierarchyImpl hierarchy = new RoleHierarchyImpl();

    @Test
    void reachesNothingFromNoAuthorities() {
        assertTrue(hierarchy.getReachableGrantedAuthorities(null).isEmpty());
        assertTrue(hierarchy.getReachableGrantedAuthorities(List.of()).isEmpty());
    }

    @Test
    void reachesThePrivilegesOfNestedGroups() {
        var viewer = new SimpleGroup("Viewers", List.of(authority("VIEW_PROJECTS")));
        var developer = new SimpleGroup("Developers", List.of(viewer, authority("EDIT_PROJECTS")));

        var reachable = names(hierarchy.getReachableGrantedAuthorities(List.of(developer, authority("ADMIN"))));

        assertEquals(Set.of("Developers", "Viewers", "VIEW_PROJECTS", "EDIT_PROJECTS", "ADMIN"), reachable);
    }

    @Test
    void reachesEachAuthorityOnce() {
        var viewer = new SimpleGroup("Viewers", List.of(authority("VIEW_PROJECTS")));
        var tester = new SimpleGroup("Testers", List.of(viewer, authority("VIEW_PROJECTS")));
        var developer = new SimpleGroup("Developers", List.of(viewer, tester));

        var reachable = hierarchy.getReachableGrantedAuthorities(List.of(developer, viewer));

        assertEquals(4, reachable.size(), reachable::toString);
        assertEquals(Set.of("Developers", "Testers", "Viewers", "VIEW_PROJECTS"), names(reachable));
    }

    @Test
    void stopsAtAGroupThatHoldsItself() {
        var privileges = new ArrayList<GrantedAuthority>();
        var group = new SimpleGroup("Loop", privileges);
        privileges.add(group);
        privileges.add(authority("DEPLOY_PROJECTS"));

        var reachable = names(hierarchy.getReachableGrantedAuthorities(List.of(group)));

        assertEquals(Set.of("Loop", "DEPLOY_PROJECTS"), reachable);
    }

    @Test
    void readsAGroupWithoutPrivileges() {
        var group = new SimpleGroup("Empty", null);

        assertEquals(Set.of("Empty"), names(hierarchy.getReachableGrantedAuthorities(List.of(group))));
    }

    private static GrantedAuthority authority(String name) {
        return new SimpleGrantedAuthority(name);
    }

    private static Set<String> names(Collection<? extends GrantedAuthority> authorities) {
        return authorities.stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
    }
}
