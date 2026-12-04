package org.openl.source.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class SourceCodeModuleEqualityTest {

    @Test
    void urlModulesAreEqualByTheirUrl() {
        var module = new URLSourceCodeModule("./test/rules/XlsCellTest.xls");

        assertEquals(new URLSourceCodeModule("./test/rules/XlsCellTest.xls"), module);
        assertEquals(new URLSourceCodeModule("./test/rules/XlsCellTest.xls").hashCode(), module.hashCode());
        assertNotEquals(new URLSourceCodeModule("./test/rules/Other.xls"), module);
        assertNotEquals("./test/rules/XlsCellTest.xls", module);
    }

    @Test
    void pathModulesAreEqualByTheirPath() {
        var module = new PathSourceCodeModule(Path.of("rules", "Main.xlsx"));

        assertEquals(new PathSourceCodeModule(Path.of("rules", "Main.xlsx")), module);
        assertEquals(new PathSourceCodeModule(Path.of("rules", "Main.xlsx")).hashCode(), module.hashCode());
        assertNotEquals(new PathSourceCodeModule(Path.of("rules", "Other.xlsx")), module);
        assertNotEquals(Path.of("rules", "Main.xlsx"), module);
    }
}
