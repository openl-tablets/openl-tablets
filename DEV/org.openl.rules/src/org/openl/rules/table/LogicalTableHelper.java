package org.openl.rules.table;

import java.util.Arrays;
import java.util.function.IntUnaryOperator;

/**
 * Helper class, that provides methods for creation logical tables and calculating logical columns and rows.
 */
public final class LogicalTableHelper {

    private LogicalTableHelper() {
    }

    /**
     * The grid column each logical column of the first table row starts with, and the one after the last.<br>
     * Each not merged cell is one logical column, several merged horizontal cells are one logical column too.
     */
    static int[] columnOffsets(IGridTable table) {
        return offsets(table.getWidth(), column -> table.getCell(column, 0).getWidth());
    }

    /**
     * The grid row each logical row of the first table column starts with, and the one after the last.<br>
     * Each not merged cell is one logical row, several merged vertical cells are one logical row too.
     */
    static int[] rowOffsets(IGridTable table) {
        return offsets(table.getHeight(), row -> table.getCell(0, row).getHeight());
    }

    private static int[] offsets(int size, IntUnaryOperator cellSize) {
        var offsets = new int[size + 1];
        var count = 0;
        var offset = 0;
        while (offset < size) {
            offset += cellSize.applyAsInt(offset);
            offsets[++count] = offset;
        }
        return count == size ? offsets : Arrays.copyOf(offsets, count + 1);
    }

    /**
     * A logical table of the source table whose columns are the logical columns of another table.
     *
     * @param table              Original source grid table.
     * @param columnOffsetsTable the table to take the columns from; a table without merged cells gives none, and the
     *                           columns are then those of the source table
     */
    public static ILogicalTable logicalTable(IGridTable table, ILogicalTable columnOffsetsTable) {
        if (columnOffsetsTable instanceof LogicalTable logicalTable) {
            return new LogicalTable(table, logicalTable.getColumnOffset(), null);
        }
        return LogicalTableHelper.logicalTable(table);
    }

    /**
     * If there is no merged cells in the top row and left column - returns {@link SimpleLogicalTable} in other case
     * return {@link LogicalTable}
     *
     * @param table Original source grid table.
     * @return {@link ILogicalTable} table with correctly calculated height and width.
     */
    public static ILogicalTable logicalTable(IGridTable table) {
        // One grid column or row is one logical one, whatever its cell is merged with
        var columnOffset = table.getWidth() == 1 ? null : columnOffsets(table);
        var rowOffset = table.getHeight() == 1 ? null : rowOffsets(table);
        if ((columnOffset == null || columnOffset.length == table.getWidth() + 1)
                && (rowOffset == null || rowOffset.length == table.getHeight() + 1)) {
            return new SimpleLogicalTable(table);
        }

        return new LogicalTable(table, columnOffset, rowOffset);
    }

    /**
     * This method will produce a logical table defined by 2 tables: leftRows and topColumns Both tables are logical
     * tables. Rows in a new table will be defined by rows in leftRows table, and columns by the columns topColumns
     * table. "Left" and "top" points to relative location of defining tables. It should be used only with "normal"
     * orientation
     */
    public static ILogicalTable mergeBounds(ILogicalTable leftRows, ILogicalTable topColumns) {
        var leftRowsGrid = leftRows.getSource();
        if (!leftRowsGrid.isNormalOrientation()) {
            throw new IllegalArgumentException("Left Rows must have Normal Orientation");
        }

        var topColumnsGrid = topColumns.getSource();
        if (!topColumnsGrid.isNormalOrientation()) {
            throw new IllegalArgumentException("Top Columns must have Normal Orientation");
        }

        var leftRowsRegion = leftRowsGrid.getRegion();
        var topColumnsRegion = topColumnsGrid.getRegion();

        var rLeft = leftRowsRegion.getRight() + 1;
        var cLeft = topColumnsRegion.getLeft();
        var left = cLeft;
        var startColumn = 0;
        if (cLeft < rLeft) {
            startColumn = topColumns.findColumnStart(rLeft - cLeft);
            left = rLeft;
        }

        var rTop = leftRowsRegion.getTop();
        var cTop = topColumnsRegion.getBottom() + 1;
        var top = rTop;
        var startRow = 0;
        if (rTop < cTop) {
            startRow = leftRows.findRowStart(cTop - rTop);
            top = cTop;
        }

        var right = topColumnsRegion.getRight();
        var bottom = leftRowsRegion.getBottom();

        if (right < left) {
            throw new IllegalArgumentException("Invalid horizontal dimension");
        }

        if (bottom < top) {
            throw new IllegalArgumentException("Invalid vertical dimension");
        }

        var gt = new GridTable(top, left, bottom, right, leftRowsGrid.getGrid());

        var nRows = leftRows.getHeight() - startRow;
        var nColumns = topColumns.getWidth() - startColumn;

        if (gt.getHeight() == nRows && gt.getWidth() == nColumns) {
            return new SimpleLogicalTable(gt);
        }

        int[] rowsOffset = new int[nRows + 1];
        int[] columnsOffset = new int[nColumns + 1];
        var rOffset = 0;
        var i = 0;
        for (; i < nRows; i++) {
            rowsOffset[i] = rOffset;
            rOffset += leftRows.getRowHeight(i + startRow);
        }
        rowsOffset[i] = rOffset;

        var cOffset = 0;
        i = 0;
        for (; i < nColumns; i++) {
            columnsOffset[i] = cOffset;
            cOffset += topColumns.getColumnWidth(i + startColumn);
        }
        columnsOffset[i] = cOffset;

        return new LogicalTable(gt, columnsOffset, rowsOffset);
    }

    /**
     * @return table with 1 column, if necessary transposed, caller is responsible to check that table is either 1xN or
     * Nx1
     */
    public static ILogicalTable make1ColumnTable(ILogicalTable t) {
        if (t.getWidth() == 1) {
            return t;
        }

        if (t.getHeight() == 1) {
            return t.transpose();
        }

        // caller is responsible to check that table is either 1xN or Nx1
        return t;

    }

    public static ILogicalTable unmergeColumns(ILogicalTable table, int fromColumn, int toColumn) {

        var gt = table.getSource();

        var gridWidth = gt.getWidth();

        if (table.getWidth() == gridWidth) {
            return table;
        }

        int[] columnOffsets = getColumnOffsets(table);

        var gridFromOffset = columnOffsets[fromColumn];

        var gridToOffset = columnOffsets[toColumn];

        if (gridToOffset - gridFromOffset == toColumn - fromColumn) {
            return table;
        }

        var gridColumnsToUnmerge = gridToOffset - gridFromOffset;

        var restOfColumns = table.getWidth() - toColumn;

        var newWidth = fromColumn + gridColumnsToUnmerge + restOfColumns;

        int[] newColumnOffsets = new int[newWidth + 1];

        System.arraycopy(columnOffsets, 0, newColumnOffsets, 0, fromColumn); // copy beginning

        var offset = columnOffsets[fromColumn];

        for (var i = 0; i < gridColumnsToUnmerge; ++i, ++offset) {
            newColumnOffsets[fromColumn + i] = offset;
        }

        System
                .arraycopy(columnOffsets, toColumn, newColumnOffsets, fromColumn + gridColumnsToUnmerge, restOfColumns + 1); // copy
        // the
        // rest+1

        return new LogicalTable(gt, newColumnOffsets, getRowOffsets(table));
    }

    private static int[] getRowOffsets(ILogicalTable table) {
        if (table instanceof LogicalTable logicalTable) {
            return logicalTable.getRowOffset();
        }

        return rowOffsets(table.getSource());
    }

    private static int[] getColumnOffsets(ILogicalTable table) {

        if (table instanceof LogicalTable logicalTable) {
            return logicalTable.getColumnOffset();
        }

        return columnOffsets(table.getSource());

    }
}
