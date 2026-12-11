package org.openl.rules.lang.xls;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.rules.runtime.RulesEngineFactory;

/**
 * Checks that the warning about a part of a table of another height marks the header of the part.
 *
 * @author Yury Molchan
 */
class TablePartProcessorTest {

    // The parts "TablePart Big column 1 of 2" of three rows and "TablePart Big column 2 of 2" of two rows.
    private static final String SRC = "test/rules/TablePartOfAnotherHeight.xlsx";

    @Test
    void marksTheHeaderOfThePart() {
        var messages = new RulesEngineFactory<>(SRC).getCompiledOpenClass()
                .getAllMessages()
                .stream()
                .map(m -> m.getSummary() + " @ " + m.getSourceLocation()
                        .substring(m.getSourceLocation().indexOf('?')))
                .toList();
        assertEquals(List.of("TablePart number 2 has height = 2 instead of 3 @ ?sheet=Main&cell=A6"), messages);
    }
}
