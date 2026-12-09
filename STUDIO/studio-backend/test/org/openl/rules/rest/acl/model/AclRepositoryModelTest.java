package org.openl.rules.rest.acl.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

import org.openl.security.acl.permission.AclRole;
import org.openl.security.acl.repository.AclRepositoryType;

class AclRepositoryModelTest {

    @Test
    void buildsTheRootOfRepositoriesWithoutName() {
        var model = AclRepositoryModel.root(AclRepositoryType.DESIGN, AclRole.VIEWER);

        assertEquals(AclRepositoryType.DESIGN, model.getId().getType());
        assertNull(model.getId().getId());
        assertEquals(AclRepositoryType.DESIGN, model.getType());
        assertEquals(AclRole.VIEWER, model.getRole());
        assertNull(model.getName());
        assertNull(model.getSid());
    }
}
