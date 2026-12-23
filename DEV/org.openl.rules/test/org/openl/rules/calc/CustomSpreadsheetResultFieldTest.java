package org.openl.rules.calc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.types.IOpenField;

/**
 * A field of the type of a spreadsheet reads its cell from any result, whatever cells the result has.
 *
 * @author Yury Molchan
 */
class CustomSpreadsheetResultFieldTest {

    private static final String[] VALUE = {"Value"};

    private static IOpenField total;

    @BeforeAll
    static void compile(@TempDir Path project) throws IOException {
        Files.writeString(project.resolve("quote.md"), """
            ---
            table: Spreadsheet SpreadsheetResult quote(Double base)
            ---

            | Step  | Value         |
            |-------|---------------|
            | Base  | `= base`      |
            | Total | `= $Base * 2` |
            """);
        var compiled = new RulesEngineFactory<>(project.toString()).getCompiledOpenClass();
        total = compiled.getOpenClass().getTypes().stream()
                .filter(type -> type.getName().equals("SpreadsheetResultquote"))
                .findFirst()
                .orElseThrow()
                .getField("$Value$Total");
        assertInstanceOf(CustomSpreadsheetResultField.class, total);
    }

    private static SpreadsheetResult result(Object[] values, String... steps) {
        var cells = new Object[values.length][];
        for (var i = 0; i < values.length; i++) {
            cells[i] = new Object[]{values[i]};
        }
        return new SpreadsheetResult(cells, steps, VALUE, steps, VALUE,
                SpreadsheetResult.buildFieldsCoordinates2(VALUE, steps, VALUE, steps));
    }

    @Test
    void readsTheCellOfResultsOfDifferentCells() {
        var quote = result(new Object[]{1.0, 2.0}, "Base", "Total");
        var other = result(new Object[]{3.0, 4.0}, "Total", "Base");
        var sameCells = new SpreadsheetResult(quote);
        sameCells.setResults(new Object[][]{{5.0}, {6.0}});
        var withoutTotal = result(new Object[]{7.0}, "Base");

        assertEquals(2.0, total.get(quote, null));
        assertEquals(3.0, total.get(other, null));
        assertEquals(2.0, total.get(quote, null));
        assertEquals(6.0, total.get(sameCells, null));
        assertNull(total.get(withoutTotal, null));
        assertEquals(3.0, total.get(other, null));
    }

    @Test
    void readsTheCellOfThreeKindsOfResultsReadInTurns() {
        var first = result(new Object[]{1.0, 2.0}, "Base", "Total");
        var second = result(new Object[]{3.0, 4.0}, "Total", "Base");
        var third = result(new Object[]{5.0, 6.0, 7.0}, "Base", "Tax", "Total");

        for (var turn = 0; turn < 3; turn++) {
            assertEquals(2.0, total.get(first, null));
            assertEquals(3.0, total.get(second, null));
            assertEquals(7.0, total.get(third, null));
            assertEquals(3.0, total.get(second, null));
        }
    }
}
