package org.openl.rules.calc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

import java.util.Collection;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.base.INamedThing;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;

class CombinedSpreadsheetResultOpenClassTest {

    /** A combined type of the given name made of the given number of types. */
    private static CombinedSpreadsheetResultOpenClass combined(String name, int types) {
        var module = mock(XlsModuleOpenClass.class);
        return new CombinedSpreadsheetResultOpenClass(module) {
            @Override
            public String getName() {
                return name;
            }

            @Override
            public Collection<CustomSpreadsheetResultOpenClass> getCombinedTypes() {
                return Collections.nCopies(types, mock(CustomSpreadsheetResultOpenClass.class));
            }
        };
    }

    @Test
    void aLongNameIsCutAfterTheLastTypeThatFits() {
        var name = String.join(" & ", List.of("SpreadsheetResult" + "A".repeat(40),
                "SpreadsheetResult" + "B".repeat(40),
                "SpreadsheetResult" + "C".repeat(40)));

        assertEquals("SpreadsheetResult" + "A".repeat(40) + " & SpreadsheetResult" + "B".repeat(40) + " &...(1) more",
                combined(name, 3).getDisplayName(INamedThing.SHORT));
    }

    @Test
    void aFirstTypeLongerThanTheLimitIsShownAlone() {
        var first = "SpreadsheetResult" + "A".repeat(200);
        var name = first + " & SpreadsheetResultB";

        assertEquals(first + " &...(1) more", combined(name, 2).getDisplayName(INamedThing.SHORT));
    }

    /** A type of a spreadsheet with the given steps in one column. */
    private static CustomSpreadsheetResultOpenClass spreadsheet(XlsModuleOpenClass module, String... steps) {
        var columns = new String[]{"Value"};
        return new CustomSpreadsheetResultOpenClass("SpreadsheetResultA", steps, columns, steps, columns,
                new String[steps.length][1], module, true);
    }

    @Test
    void followsTheChangesOfItsTypesUntilDetached() {
        var module = mock(XlsModuleOpenClass.class);
        var type = spreadsheet(module, "Total");
        var combined = new CombinedSpreadsheetResultOpenClass(module);
        combined.updateWithType(type);

        type.updateWithType(spreadsheet(module, "Tax"));
        assertArrayEquals(new String[]{"Total", "Tax"}, combined.getRowNames());

        combined.detach();
        type.updateWithType(spreadsheet(module, "Fee"));
        assertArrayEquals(new String[]{"Total", "Tax", "Fee"}, type.getRowNames());
        assertArrayEquals(new String[]{"Total", "Tax"}, combined.getRowNames());
    }
}
