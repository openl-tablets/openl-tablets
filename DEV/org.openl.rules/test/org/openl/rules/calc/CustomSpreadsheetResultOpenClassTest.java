package org.openl.rules.calc;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

import org.openl.types.NullOpenClass;
import org.openl.types.java.JavaOpenClass;

class CustomSpreadsheetResultOpenClassTest {
    @Test
    void fieldsDifferingOnlyInCaseCoexistAfterALookup() {
        var openClass = new CustomSpreadsheetResultOpenClass("CSR1", null, true);
        openClass.getField("$f1", true);
        var lowerCase = new CustomSpreadsheetResultField(null, "$f1", JavaOpenClass.OBJECT);
        var upperCase = new CustomSpreadsheetResultField(null, "$F1", JavaOpenClass.OBJECT);

        openClass.addField(lowerCase);
        openClass.addField(upperCase);

        assertSame(lowerCase, openClass.getField("$f1", true));
        assertSame(upperCase, openClass.getField("$F1", true));
    }

    @Test
    void aTypeExtendedByAnotherHoldsTheCellsOfBoth() {
        var type = new CustomSpreadsheetResultOpenClass("A",
                new String[]{"r1", "r2"},
                new String[]{"Value"},
                new String[]{"r1", "r2"},
                new String[]{"Value"},
                new String[][]{{"one"}, {"two"}},
                null,
                true);
        var other = new CustomSpreadsheetResultOpenClass("B",
                new String[]{"r2", "r3"},
                new String[]{"Value", "Other"},
                new String[]{"r2", "r3"},
                new String[]{"Value", "Other"},
                new String[][]{{"the second", "x"}, {"three", "y"}},
                null,
                true);

        type.updateWithType(other);
        var result = (SpreadsheetResult) type.newInstance(null);
        result.setFieldValue("$Other$r3", 5);
        result.setFieldValue("$Value$r1", 1);

        assertArrayEquals(new String[]{"r1", "r2", "r3"}, result.getRowNames());
        assertArrayEquals(new String[]{"Value", "Other"}, result.getColumnNames());
        assertEquals(5, result.getValue(2, 1));
        assertEquals(1, result.getValue(0, 0));
    }

    @Test
    void anExtendedTypeKeepsTheBestDescriptionOfEachCell() {
        var type = withDescriptions("A", new String[]{"r1", "r2"}, new String[]{"Value"},
                new String[][]{{"one"}, {null}});
        type.updateWithType(withDescriptions("B", new String[]{"r2", "r3"}, new String[]{"Value", "Other"},
                new String[][]{{"two", "x"}, {"three", "y"}}));
        var extended = type.getDescriptions();
        var extendedRows = Arrays.stream(extended).map(String[]::clone).toArray(String[][]::new);

        type.updateWithType(withDescriptions("C", new String[]{"r3", "r1"}, new String[]{"Other"},
                new String[][]{{"zz"}, {"w"}}));

        assertArrayEquals(new String[]{"r1", "r2", "r3"}, type.getRowNames());
        assertArrayEquals(new String[][]{{"one", "w"}, {"two", "x"}, {"three", "zz"}}, type.getDescriptions());
        // the descriptions the type had before are left as they were
        assertArrayEquals(extendedRows, extended);
    }

    @Test
    void aRowNameRepeatedByATableTakesTheDescriptionsOfItsFirstRow() {
        var type = new CustomSpreadsheetResultOpenClass("Any", null, false);
        type.updateWithType(withDescriptions("A", new String[]{"r1", "r1"}, new String[]{"Value"},
                new String[][]{{"a"}, {"bb"}}));
        type.updateWithType(withDescriptions("B", new String[]{"r1", "r2"}, new String[]{"Value"},
                new String[][]{{"ccc"}, {"d"}}));

        assertArrayEquals(new String[]{"r1", "r1", "r2"}, type.getRowNames());
        assertArrayEquals(new String[][]{{"ccc"}, {"ccc"}, {"d"}}, type.getDescriptions());
    }

    private static CustomSpreadsheetResultOpenClass withDescriptions(String name,
                                                                     String[] rows,
                                                                     String[] columns,
                                                                     String[][] descriptions) {
        return new CustomSpreadsheetResultOpenClass(name, rows, columns, rows, columns, descriptions, null, true);
    }

    @Test
    void testIsAssignableFromNullOpenClass() {
        var openClass = new CustomSpreadsheetResultOpenClass("CSR1", null, true);
        assertFalse(openClass.isAssignableFrom(NullOpenClass.the));
    }
}
