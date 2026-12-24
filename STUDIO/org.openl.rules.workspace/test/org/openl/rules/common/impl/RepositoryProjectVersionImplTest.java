package org.openl.rules.common.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class RepositoryProjectVersionImplTest {

    @Test
    void takesItsNumbersFromTheVersion() {
        var version = new RepositoryProjectVersionImpl(new CommonVersionImpl("1.2.3"), null);

        assertEquals(1, version.getMajor());
        assertEquals(2, version.getMinor());
        assertEquals("3", version.getRevision());
    }

    @Test
    void equalVersionsOfOneRevisionHaveOneHashCode() {
        var version1 = new RepositoryProjectVersionImpl(new CommonVersionImpl("1.2.3"), null);
        var version2 = new RepositoryProjectVersionImpl(new CommonVersionImpl("4.5.3"), null);

        assertEquals(version1, version2);
        assertEquals(version1.hashCode(), version2.hashCode());
        assertEquals(new CommonVersionImpl("3").hashCode(), version1.hashCode(), "as the version it is made of");
    }

    @Test
    void requiresAVersion() {
        assertThrows(NullPointerException.class, () -> new RepositoryProjectVersionImpl(null, null));
    }
}
