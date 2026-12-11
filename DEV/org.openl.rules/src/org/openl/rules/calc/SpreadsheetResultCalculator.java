package org.openl.rules.calc;

import java.util.Map;

import lombok.Getter;

import org.openl.exception.OpenLRuntimeException;
import org.openl.rules.calc.element.SpreadsheetCellField;
import org.openl.rules.calc.element.SpreadsheetCellType;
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

    private final Object[][] results;

    public SpreadsheetResultCalculator(Spreadsheet spreadsheet,
                                       IDynamicObject targetModule,
                                       Object[] params,
                                       IRuntimeEnv env,
                                       Object[][] preCalculatedResult) {
        this.spreadsheet = spreadsheet;
        this.targetModule = targetModule;
        this.params = params;
        this.env = env;
        if (preCalculatedResult == null) {
            this.results = new Object[spreadsheet.getHeight()][spreadsheet.getWidth()];
        } else {
            this.results = clonePrecalculatedResults(preCalculatedResult);
        }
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
        var result = results[row][column];
        if (result == EMPTY_CELL) {
            return null;
        }
        if (result == DESCRIPTION_CELL) {
            return null;
        }
        if (result == CALCULATING) {
            throw new OpenLRuntimeException("The cell '$%s$%s' of the Spreadsheet '%s' needs its own value.".formatted(
                    spreadsheet.getColumnNames()[column],
                    spreadsheet.getRowNames()[row],
                    spreadsheet.getName()));
        }

        // cells[][] is also indexed with logical indices
        var spreadsheetCell = spreadsheet.getCells()[row][column];
        if (result != METHOD_VALUE) {
            var resolved = false;
            if (spreadsheetCell.getSpreadsheetCellType() == SpreadsheetCellType.METHOD) {
                resolved = env.getTracer().resolveTraceNode(spreadsheetCell, this, params, env, this);
            }
            if (!resolved) {
                env.getTracer().put(spreadsheetCell, "cell", result);
            }
            return result;
        }
        results[row][column] = CALCULATING;
        try {
            result = env.getTracer().invoke(spreadsheetCell, this, params, env, this);
        } finally {
            results[row][column] = METHOD_VALUE;
        }
        results[row][column] = result;
        return result;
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
        return spreadsheet.getWidth();
    }

    /**
     * Calculates every cell and gives their values.
     *
     * <p>The calculator gives its own array of the values, not a copy of it. An empty cell and a description cell give
     * {@code null}. A later call gives the same array again.
     */
    public Object[][] getValues() {
        var height = height();
        var width = width();
        for (var row = 0; row < height; row++) {
            for (var col = 0; col < width; col++) {
                getValue(row, col);
            }
        }
        // Every cell holds its value now, but the empty and the description ones hold their markers
        for (var row : results) {
            for (var col = 0; col < row.length; col++) {
                if (row[col] == EMPTY_CELL || row[col] == DESCRIPTION_CELL) {
                    row[col] = null;
                }
            }
        }
        return results;
    }
}
