package org.openl.rules.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;

import org.junit.jupiter.api.Test;

class SimpleGroupTest {

    @Test
    void aGroupBuiltByNameHoldsNoPrivilege() {
        var group = new SimpleGroup();
        group.setName("ADMIN");

        assertEquals(List.of(), List.copyOf(group.getPrivileges()));
        assertFalse(group.hasPrivilege(Privileges.ADMIN.getAuthority()));
    }
}
