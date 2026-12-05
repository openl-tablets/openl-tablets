package org.openl.rules.table.properties.def;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;

import org.junit.jupiter.api.Test;

import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.table.properties.inherit.InheritanceLevel;

class DefaultPropertyDefinitionsTest {

    @Test
    void dimensionalPropertiesCategoryTest() {
        for (TablePropertyDefinition tablePropertyDefinition : DefaultPropertyDefinitions.getDefaultDefinitions()) {
            if (tablePropertyDefinition.isDimensional()) {
                var inheritanceLevels = tablePropertyDefinition.getInheritanceLevel();
                var set = new HashSet<>(Arrays.asList(inheritanceLevels));
                if (!set.contains(InheritanceLevel.CATEGORY)) {
                    fail("All dimensional properties must have CATEGORY inheritance level.");
                }
                if (!set.contains(InheritanceLevel.MODULE)) {
                    fail("All dimensional properties must have MODULE inheritance level.");
                }
                if (!set.contains(InheritanceLevel.TABLE)) {
                    fail("All dimensional properties must have TABLE inheritance level.");
                }
            }
        }
    }

    @Test
    void dimensionalPropertiesNodeTypeTest() {
        var dimensionalPropertiesNodeTypes = EnumSet.of(XlsNodeTypes.XLS_DT,
                XlsNodeTypes.XLS_SPREADSHEET,
                XlsNodeTypes.XLS_TBASIC,
                XlsNodeTypes.XLS_COLUMN_MATCH,
                XlsNodeTypes.XLS_METHOD,
                XlsNodeTypes.XLS_PROPERTIES);
        final var failMessage = "All dimensional properties must have XLS_DT, XLS_SPREADSHEET, XLS_TBASIC, XLS_COLUMN_MATCH, XLS_METHOD, XLS_PROPERTIES only in table types.";
        for (TablePropertyDefinition tablePropertyDefinition : DefaultPropertyDefinitions.getDefaultDefinitions()) {
            if (tablePropertyDefinition.isDimensional()) {
                var set = new HashSet<>(Arrays.asList(tablePropertyDefinition.getTableType()));
                set.retainAll(dimensionalPropertiesNodeTypes);
                assertEquals(dimensionalPropertiesNodeTypes.size(), set.size(), failMessage);
            }
        }
    }

    @Test
    void infoPropertiesInheritanceTypeTest() {
        final var failMessage = "All info properties must have TABLE inheritance level.";
        for (TablePropertyDefinition tablePropertyDefinition : DefaultPropertyDefinitions.getDefaultDefinitions()) {
            if ("Info".equalsIgnoreCase(tablePropertyDefinition.getGroup())) {
                var levels = Arrays.asList(tablePropertyDefinition.getInheritanceLevel());
                assertTrue(levels.contains(InheritanceLevel.TABLE), failMessage);
            }
        }
    }

    @Test
    void versionPropertiesInheritanceTypeTest() {
        final var failMessage = "All version properties must have TABLE inheritance level only.";
        for (TablePropertyDefinition tablePropertyDefinition : DefaultPropertyDefinitions.getDefaultDefinitions()) {
            if ("Version".equalsIgnoreCase(tablePropertyDefinition.getGroup())) {
                assertArrayEquals(new InheritanceLevel[]{InheritanceLevel.TABLE},
                        tablePropertyDefinition.getInheritanceLevel(),
                        failMessage);
            }
        }
    }

    @Test
    void versionPropertiesNodeTypeTest() {
        var dimensionalPropertiesNodeTypes = EnumSet.of(XlsNodeTypes.XLS_DT,
                XlsNodeTypes.XLS_SPREADSHEET,
                XlsNodeTypes.XLS_TBASIC,
                XlsNodeTypes.XLS_COLUMN_MATCH,
                XlsNodeTypes.XLS_METHOD);
        final var failMessage = "All dimensional properties must have XLS_DT, XLS_SPREADSHEET, XLS_TBASIC, XLS_COLUMN_MATCH, XLS_METHOD only in table types.";
        for (TablePropertyDefinition tablePropertyDefinition : DefaultPropertyDefinitions.getDefaultDefinitions()) {
            if ("Version".equalsIgnoreCase(tablePropertyDefinition.getGroup())) {
                var set = new HashSet<>(Arrays.asList(tablePropertyDefinition.getTableType()));
                set.retainAll(dimensionalPropertiesNodeTypes);
                assertEquals(dimensionalPropertiesNodeTypes.size(), set.size(), failMessage);
            }
        }
    }

}
