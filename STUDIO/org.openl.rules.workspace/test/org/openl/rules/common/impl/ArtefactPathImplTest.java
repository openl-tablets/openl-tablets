package org.openl.rules.common.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * The path of a file or a folder of a project, as its names from the root.
 */
class ArtefactPathImplTest {

    @Test
    void splitsAPathIntoItsNames() {
        var path = new ArtefactPathImpl("rules/main/Rules.xlsx");

        assertEquals(List.of("rules", "main", "Rules.xlsx"), List.copyOf(path.getSegments()));
        assertEquals("rules/main/Rules.xlsx", path.getStringValue());
    }

    @Test
    void readsAPathFromTheRootAsARelativeOne() {
        var absolute = new ArtefactPathImpl("/rules/Rules.xlsx");
        var relative = new ArtefactPathImpl("rules/Rules.xlsx");

        assertEquals("rules/Rules.xlsx", absolute.getStringValue());
        assertEquals(relative, absolute);
        assertEquals(relative.hashCode(), absolute.hashCode());
    }

    @Test
    void readsTheRootAsNoNames() {
        assertTrue(new ArtefactPathImpl("").getSegments().isEmpty());
        assertTrue(new ArtefactPathImpl("/").getSegments().isEmpty());
        assertEquals("", new ArtefactPathImpl("/").getStringValue());
    }

    @Test
    void keepsTheSpacesAndSymbolsOfTheNames() {
        var path = new ArtefactPathImpl("My Project/a+b %20.xlsx");

        assertEquals(List.of("My Project", "a+b %20.xlsx"), List.copyOf(path.getSegments()));
        assertNotEquals(new ArtefactPathImpl("My Project/a b  .xlsx"), path);
    }
}
