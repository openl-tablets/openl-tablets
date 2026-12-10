package org.openl.studio.security;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;

import org.openl.rules.security.Group;
import org.openl.rules.webstudio.service.GroupManagementService;
import org.openl.rules.webstudio.service.UserManagementService;

class GetUserPrivilegesTest {

    private static final String DEFAULT_GROUP = "Viewers";

    private final UserManagementService users = mock(UserManagementService.class);
    private final GroupManagementService groups = mock(GroupManagementService.class);
    private final GetUserPrivileges privileges = new GetUserPrivileges(users, groups, DEFAULT_GROUP);

    /** A missing default group is created by the first sign-in and given to the user. */
    @Test
    void aMissingDefaultGroupIsCreated() {
        var group = mock(Group.class);
        when(groups.getGroupByName(DEFAULT_GROUP)).thenReturn(null, group);

        var granted = privileges.apply("user", List.of());

        verify(groups).addGroup(DEFAULT_GROUP, "A default group for authenticated users");
        assertSame(group, granted.iterator().next());
    }

    /** A sign-in that loses the race to create the default group takes the group the other sign-in created. */
    @Test
    void aDefaultGroupCreatedMeanwhileIsTaken() {
        var group = mock(Group.class);
        when(groups.getGroupByName(DEFAULT_GROUP)).thenReturn(null, group);
        doThrow(new IllegalStateException("Duplicate group name")).when(groups)
                .addGroup(DEFAULT_GROUP, "A default group for authenticated users");

        var granted = privileges.apply("user", List.of());

        assertSame(group, granted.iterator().next());
    }

    /** A failure to create the default group that left no group is not hidden. */
    @Test
    void aFailureThatCreatedNoGroupIsReported() {
        var failure = new IllegalStateException("The database is down");
        doThrow(failure).when(groups).addGroup(DEFAULT_GROUP, "A default group for authenticated users");
        var empty = List.<GrantedAuthority>of();

        var thrown = assertThrows(IllegalStateException.class, () -> privileges.apply("user", empty));

        assertSame(failure, thrown);
    }
}
