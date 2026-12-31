package org.openl.rules.calc;

import java.util.Arrays;
import java.util.Map;

import lombok.Getter;
import org.jspecify.annotations.Nullable;

import org.openl.exception.OpenLRuntimeException;
import org.openl.rules.calc.element.SpreadsheetCellField;
import org.openl.types.IDynamicObject;
import org.openl.types.IOpenClass;
import org.openl.vm.IRuntimeEnv;

public class SpreadsheetResultCalculator implements IDynamicObject {
    public static final Object METHOD_VALUE = new Object();
    public static final Object EMPTY_CELL = new Object();
    public static final Object DESCRIPTION_CELL = new Object();
    /** The value of a cell being calculated: a cell that needs it refers to itself, maybe through other cells. */
    private static final Object CALCULATING = new Object();

    @Getter
    private final Spreadsheet spreadsheet;
    /**
     * OpenL module
     */
    protected final IDynamicObject targetModule;
    /**
     * Copy of the spreadsheet call parameters.
     */
    protected final Object[] params;
    /**
     * Copy of the call environment.
     */
    protected final IRuntimeEnv env;

    /** The values of the cells as rows; a cell not calculated yet holds its marker. Made on demand of all cells. */
    private Object @Nullable [][] results;
    /** The values of all cells in one array, row after row, when the calculator keeps them so; {@code null} else. */
    private final Object @Nullable [] cells;
    private final int width;

    public SpreadsheetResultCalculator(Spreadsheet spreadsheet,
                                       IDynamicObject targetModule,
                                       Object[] params,
                                       IRuntimeEnv env,
                                       Object[][] preCalculatedResult) {
        this.spreadsheet = spreadsheet;
        this.targetModule = targetModule;
        this.params = params;
        this.env = env;
        this.width = spreadsheet.getWidth();
        this.cells = null;
        if (preCalculatedResult == null) {
            this.results = new Object[spreadsheet.getHeight()][spreadsheet.getWidth()];
        } else {
            this.results = clonePrecalculatedResults(preCalculatedResult);
        }
    }

    /**
     * Makes a calculator that keeps the values of all cells in one array, which is cheaper to make for a call than
     * the rows of cells are. It suits a Spreadsheet whose result is made of some cells.
     *
     * @param preCalculatedCells the values known before the call, row after row; a cell to calculate holds its marker
     */
    SpreadsheetResultCalculator(Spreadsheet spreadsheet,
                                IDynamicObject targetModule,
                                Object[] params,
                                IRuntimeEnv env,
                                Object[] preCalculatedCells) {
        this.spreadsheet = spreadsheet;
        this.targetModule = targetModule;
        this.params = params;
        this.env = env;
        this.width = spreadsheet.getWidth();
        this.cells = preCalculatedCells.clone();
    }

    private Object[][] clonePrecalculatedResults(Object[][] preCalculatedResult) {
        var res = preCalculatedResult.clone();
        for (var i = 0; i < res.length; i++) {
            res[i] = preCalculatedResult[i].clone();
        }

        return res;
    }

    @Override
    public Object getFieldValue(String name) {

        var field = spreadsheet.getSpreadsheetType().getField(name);

        if (field == null) {
            return targetModule.getFieldValue(name);
        }

        var cellField = (SpreadsheetCellField) field;

        var row = cellField.getCell().getRowIndex();
        var column = cellField.getCell().getColumnIndex();

        return getValue(row, column);
    }

    @Override
    public Map<String, Object> getFieldValues() {
        throw new UnsupportedOperationException("Should not be called, this is only used in NicePrinter");
    }

    @Override
    public IOpenClass getType() {
        return spreadsheet.getSpreadsheetType();
    }

    /**
     * Gets the value at the specified logical row and column indices.
     *
     * @param row    logical row index (0-based, excludes description rows)
     * @param column logical column index (0-based, excludes description columns)
     * @return the calculated value at the specified cell
     */
    public Object getValue(int row, int column) {
        // row and column are logical indices (from SpreadsheetCell which now stores logical indices)
        var values = cells != null ? cells : results[row];
        var index = cells != null ? row * width + column : column;
        var result = values[index];
        if (result == EMPTY_CELL || result == DESCRIPTION_CELL) {
            return null;
        }
        if (result == CALCULATING) {
            throw needsItsOwnValue(row, column);
        }
        // cells[][] is also indexed with logical indices
        var spreadsheetCell = spreadsheet.getCells()[row][column];
        if (result == METHOD_VALUE) {
            if (spreadsheetCell.isMethodCell()) {
                return calculate(values, index, row, column);
            }
            // A stored date belongs to this call, but reading it is not a formula step in the debugger.
            result = spreadsheetCell.invoke(this, params, env);
            values[index] = result;
        }
        var resolved = false;
        if (spreadsheetCell.isMethodCell()) {
            resolved = env.getTracer().resolveTraceNode(spreadsheetCell, this, params, env, this);
        }
        if (!resolved) {
            env.getTracer().put(spreadsheetCell, "cell", result);
        }
        return result;
    }

    private Object calculate(Object[] values, int index, int row, int column) {
        var spreadsheetCell = spreadsheet.getCells()[row][column];
        Object result;
        values[index] = CALCULATING;
        try {
            result = env.getTracer().invoke(spreadsheetCell, this, params, env, this);
        } finally {
            values[index] = METHOD_VALUE;
        }
        values[index] = result;
        return result;
    }

    private OpenLRuntimeException needsItsOwnValue(int row, int column) {
        return new OpenLRuntimeException("The cell '$%s$%s' of the Spreadsheet '%s' needs its own value.".formatted(
                spreadsheet.getColumnNames()[column],
                spreadsheet.getRowNames()[row],
                spreadsheet.getName()));
    }

    private int height() {
        return spreadsheet.getHeight();
    }

    @Override
    public void setFieldValue(String name, Object value) {
        targetModule.setFieldValue(name, value);
    }

    @Override
    public String toString() {
        return "Spreadsheet[" + width() + " x " + height() + "]";
    }

    private int width() {
        return width;
    }

    /**
     * Calculates every cell and gives their values.
     *
     * <p>The calculator gives its own array of the values, not a copy of it. An empty cell and a description cell give
     * {@code null}. A later call gives the same array again.
     */
    public Object[][] getValues() {
        calculateAll();
        var rows = results;
        if (rows == null) {
            rows = new Object[height()][];
            for (var row = 0; row < rows.length; row++) {
                rows[row] = Arrays.copyOfRange(cells, row * width, (row + 1) * width);
            }
            results = rows;
        }
        return rows;
    }

    /**
     * Calculates every cell and gives the value of one of them. An empty cell and a description cell give
     * {@code null}.
     */
    public @Nullable Object getValueOfAll(int row, int column) {
        calculateAll();
        return cells != null ? cells[row * width + column] : results[row][column];
    }

    private void calculateAll() {
        var height = height();
        for (var row = 0; row < height; row++) {
            for (var col = 0; col < width; col++) {
                getValue(row, col);
            }
        }
        // Every cell holds its value now, but the empty and the description ones hold their markers
        if (cells != null) {
            clearMarkers(cells);
        } else {
            for (var row : results) {
                clearMarkers(row);
            }
        }
    }

    private static void clearMarkers(Object[] values) {
        for (var i = 0; i < values.length; i++) {
            if (values[i] == EMPTY_CELL || values[i] == DESCRIPTION_CELL) {
                values[i] = null;
            }
        }
    }
}
