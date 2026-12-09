package org.openl.binding.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.rules.calc.CustomSpreadsheetResultOpenClass;

class FieldBoundNodeUsageCreatorTest {

    private static List<CustomSpreadsheetResultOpenClass> types(String... names) {
        return Arrays.stream(names)
                .map(name -> new CustomSpreadsheetResultOpenClass("SpreadsheetResult" + name, null, true))
                .toList();
    }

    @Test
    void listsAllTablesUpToTheLimit() {
        assertEquals("A, B, C", FieldBoundNodeUsageCreator.concatenateSpreadsheetResultTables(types("A", "B", "C")));
    }

    @Test
    void countsTheTablesLeftOutOverTheLimit() {
        assertEquals("A, B, C...(2) more",
                FieldBoundNodeUsageCreator.concatenateSpreadsheetResultTables(types("A", "B", "C", "D", "E")));
    }

    @Test
    void countsTheTablesLeftOutOverTheLength() {
        var longName = "L".repeat(30);
        assertEquals(longName + "...(2) more",
                FieldBoundNodeUsageCreator.concatenateSpreadsheetResultTables(types(longName, longName, "C")));
    }
}
