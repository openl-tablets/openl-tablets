package org.openl.studio.security.pat.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import org.openl.rules.security.Group;
import org.openl.rules.security.standalone.dao.UserDao;
import org.openl.rules.security.standalone.persistence.User;
import org.openl.rules.webstudio.service.AdminUsers;
import org.openl.rules.webstudio.service.ExternalGroupService;
import org.openl.rules.webstudio.service.UserInfoUserDetailsServiceImpl;

/**
 * A user signed in with a Personal Access Token gets the privileges of the external groups it has, as a user who
 * signs in interactively does.
 */
class PatUserInfoUserDetailsServiceImplTest {

    private final UserDao userDao = mock(UserDao.class);
    private final AdminUsers adminUsers = mock(AdminUsers.class);
    private final ExternalGroupService externalGroups = mock(ExternalGroupService.class);
    private final List<Collection<? extends GrantedAuthority>> mapped = new ArrayList<>();
    private final GrantedAuthority privilege = new SimpleGrantedAuthority("EDIT_PROJECTS");

    @BeforeEach
    void setUp() {
        var user = new User();
        user.setLoginName("jdoe");
        user.setPasswordHash("{noop}secret");
        user.setFirstName("John");
        user.setSurname("Doe");
        user.setEmail("jdoe@example.com");
        user.setDisplayName("John Doe");
        when(userDao.getUserByName("jdoe")).thenReturn(user);
    }

    private Collection<GrantedAuthority> mapPrivileges(String name, Collection<? extends GrantedAuthority> extra) {
        assertEquals("jdoe", name);
        mapped.add(extra);
        return List.of(privilege);
    }

    @Test
    void grantsThePrivilegesOfTheExternalGroupsOfTheUser() {
        var group = mock(Group.class);
        when(externalGroups.findAllForUser("jdoe")).thenReturn(List.of(group));
        var service = new PatUserInfoUserDetailsServiceImpl(userDao, adminUsers, this::mapPrivileges, externalGroups);

        var user = service.loadUserByUsername("jdoe");

        assertEquals(List.of(List.of(group)), mapped);
        assertEquals(List.of(privilege), List.copyOf(user.getAuthorities()));
        assertEquals("jdoe", user.getUsername());
        assertEquals("{noop}secret", user.getPassword());
        assertEquals("John", user.getFirstName());
        assertEquals("Doe", user.getLastName());
        assertEquals("jdoe@example.com", user.getEmail());
        assertEquals("John Doe", user.getDisplayName());
    }

    @Test
    void grantsNoExternalPrivilegesToAUserSignedInOtherwise() {
        var service = new UserInfoUserDetailsServiceImpl(userDao, adminUsers, this::mapPrivileges);

        var user = service.loadUserByUsername("jdoe");

        assertEquals(1, mapped.size());
        assertTrue(mapped.getFirst().isEmpty());
        assertEquals(List.of(privilege), List.copyOf(user.getAuthorities()));
        verifyNoInteractions(externalGroups);
    }

    @Test
    void createsASuperuserBeforeReadingIt() {
        var service = new PatUserInfoUserDetailsServiceImpl(userDao, adminUsers, this::mapPrivileges, externalGroups);

        service.loadUserByUsername("jdoe");

        var order = inOrder(adminUsers, userDao);
        order.verify(adminUsers).initIfSuperuser("jdoe");
        order.verify(userDao).getUserByName("jdoe");
    }

    @Test
    void refusesAnUnknownUser() {
        var service = new PatUserInfoUserDetailsServiceImpl(userDao, adminUsers, this::mapPrivileges, externalGroups);

        var e = assertThrows(UsernameNotFoundException.class, () -> service.loadUserByUsername("ghost"));

        assertEquals("Unknown user: 'ghost'", e.getMessage());
        assertTrue(mapped.isEmpty());
        verifyNoInteractions(externalGroups);
    }
}
