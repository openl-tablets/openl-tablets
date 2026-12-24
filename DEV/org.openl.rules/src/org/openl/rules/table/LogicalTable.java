package org.openl.rules.table;

import lombok.Getter;
import org.jspecify.annotations.Nullable;

/**
 * Fully implementation for {@link ILogicalTable} interface.<br>
 * Logical Table consists of logical columns and rows (created as a result of merged cells). Each merged region is taken
 * as one cell.<br>
 * Use {@link LogicalTableHelper#logicalTable(IGridTable)}
 * {@link LogicalTableHelper#logicalTable(IGridTable, ILogicalTable)} to correctly construct this object.
 *
 * @author snshor
 */
public class LogicalTable extends ALogicalTable {

    @Getter
    private final int[] rowOffset;

    @Getter
    private final int[] columnOffset;

    /**
     * @param columnOffset the grid columns the logical ones start with, and the one after the last; {@code null} to
     *                     take them from the merged cells of the first row
     * @param rowOffset    the same for the rows; {@code null} to take them from the first column
     */
    public LogicalTable(IGridTable table, int @Nullable [] columnOffset, int @Nullable [] rowOffset) {
        super(table);
        this.columnOffset = columnOffset == null ? LogicalTableHelper.columnOffsets(table) : columnOffset;
        this.rowOffset = rowOffset == null ? LogicalTableHelper.rowOffsets(table) : rowOffset;
    }

    @Override
    public int getWidth() {
        return columnOffset.length - 1;
    }

    @Override
    public int getHeight() {
        return rowOffset.length - 1;
    }

    @Override
    public int findColumnStart(int gridOffset) {
        return findStart(columnOffset, gridOffset, "column", "width");
    }

    @Override
    public int findRowStart(int gridOffset) {
        return findStart(rowOffset, gridOffset, "row", "height");
    }

    private static int findStart(int[] offsets, int gridOffset, String line, String size) {
        for (var i = 0; i < offsets.length - 1; i++) {
            if (offsets[i] == gridOffset) {
                return i;
            }
            if (offsets[i] > gridOffset) {
                throw new TableException("gridOffset does not match %s start".formatted(line));
            }
        }
        throw new TableException("gridOffset is higher than table's %s".formatted(size));
    }

    @Override
    public int getColumnWidth(int column) {
        return columnOffset[column + 1] - columnOffset[column];
    }

    @Override
    public int getRowHeight(int row) {
        return rowOffset[row + 1] - rowOffset[row];
    }

    @Override
    public ILogicalTable getSubtable(int column, int row, int width, int height) {
        if (width == 0 || height == 0) {
            return null;
        }
        var startRow = rowOffset[row];
        var endRow = rowOffset[row + height];
        var startColumn = columnOffset[column];
        var endColumn = columnOffset[column + width];

        return LogicalTableHelper
                .logicalTable(getSource().getSubtable(startColumn, startRow, endColumn - startColumn, endRow - startRow));
    }

    @Override
    public ICell getCell(int column, int row) {
        var r = rowOffset[row];
        var c = columnOffset[column];
        return getSource().getCell(c, r);
    }
}
