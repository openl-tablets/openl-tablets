package org.openl.rules.calc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import org.openl.rules.calc.element.SpreadsheetCell;
import org.openl.vm.SimpleRuntimeEnv;

/**
 * A spreadsheet call calculates its cells into an array of its own and gives that array as its values.
 *
 * @author Yury Molchan
 */
class SpreadsheetResultCalculatorTest {

    private static final Object METHOD = SpreadsheetResultCalculator.METHOD_VALUE;
    private static final Object EMPTY = SpreadsheetResultCalculator.EMPTY_CELL;
    private static final Object DESCRIPTION = SpreadsheetResultCalculator.DESCRIPTION_CELL;

    @Test
    void givesTheValuesOfAllCellsWithNullForEmptyAndDescriptionCells() {
        var formula = cell(42);
        var spreadsheet = spreadsheet(new SpreadsheetCell[][]{{cell(null), cell(null)}, {formula, cell(null)}});
        Object[][] preCalculated = {{EMPTY, 5}, {METHOD, DESCRIPTION}};
        var calculator = new SpreadsheetResultCalculator(spreadsheet, null, new Object[0], new SimpleRuntimeEnv(),
                preCalculated);

        var values = calculator.getValues();

        assertArrayEquals(new Object[][]{{null, 5}, {42, null}}, values);
        assertSame(values, calculator.getValues());
        verify(formula, times(1)).invoke(any(), any(), any());
        assertArrayEquals(new Object[][]{{EMPTY, 5}, {METHOD, DESCRIPTION}}, preCalculated);
    }

    @Test
    void givesTheSameValuesWhenItKeepsAllCellsInOneArray() {
        var formula = cell(42);
        var spreadsheet = spreadsheet(new SpreadsheetCell[][]{{cell(null), cell(null)}, {formula, cell(null)}});
        Object[] preCalculated = {EMPTY, 5, METHOD, DESCRIPTION};
        var calculator = new SpreadsheetResultCalculator(spreadsheet, null, new Object[0], new SimpleRuntimeEnv(),
                preCalculated);

        assertEquals(42, calculator.getValue(1, 0));
        assertEquals(5, calculator.getValueOfAll(0, 1));
        assertNull(calculator.getValueOfAll(0, 0));
        var values = calculator.getValues();

        assertArrayEquals(new Object[][]{{null, 5}, {42, null}}, values);
        assertSame(values, calculator.getValues());
        verify(formula, times(1)).invoke(any(), any(), any());
        assertArrayEquals(new Object[]{EMPTY, 5, METHOD, DESCRIPTION}, preCalculated);
    }

    private static Spreadsheet spreadsheet(SpreadsheetCell[][] cells) {
        var spreadsheet = mock(Spreadsheet.class);
        when(spreadsheet.getHeight()).thenReturn(cells.length);
        when(spreadsheet.getWidth()).thenReturn(cells[0].length);
        when(spreadsheet.getCells()).thenReturn(cells);
        return spreadsheet;
    }

    private static SpreadsheetCell cell(Object value) {
        var cell = mock(SpreadsheetCell.class);
        when(cell.invoke(any(), any(), any())).thenReturn(value);
        return cell;
    }
}
