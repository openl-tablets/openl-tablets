package org.openl.rules.calc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import org.openl.exception.OpenLRuntimeException;
import org.openl.rules.runtime.RulesEngineFactory;

/**
 * Checks that a cell of a Spreadsheet that needs its own value fails with a message instead of overflowing the stack.
 *
 * @author Yury Molchan
 */
class SpreadsheetCellCycleTest {

    // The cell $Other$B of "self" needs itself when a > 0; $Value$A of "cycle" needs $Value$C, which needs it, too.
    private static final String SRC = "test/rules/calc1/SpreadsheetCellsNeedingTheirOwnValue.xlsx";

    public interface Rules {
        SpreadsheetResult self(Integer a);

        SpreadsheetResult cycle(Integer a);
    }

    private final Rules rules = new RulesEngineFactory<>(SRC, Rules.class).newEngineInstance();

    @Test
    void cellNeedingItself() {
        var e = assertThrows(OpenLRuntimeException.class, () -> rules.self(1));
        assertEquals("The cell '$Other$B' of the Spreadsheet 'self' needs its own value.", e.getMessage());
        assertEquals(0, rules.self(0).getFieldValue("$Other$B"));
    }

    @Test
    void cellNeedingItselfThroughOtherCells() {
        var e = assertThrows(OpenLRuntimeException.class, () -> rules.cycle(1));
        assertEquals("The cell '$Value$A' of the Spreadsheet 'cycle' needs its own value.", e.getMessage());
        assertEquals(2, rules.cycle(0).getFieldValue("$Value$C"));
    }
}
