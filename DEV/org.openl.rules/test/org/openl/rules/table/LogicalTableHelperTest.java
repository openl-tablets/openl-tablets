package org.openl.rules.table;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.rules.dt.DecisionTableHelper;

/**
 * Covers the logical columns and rows a table gets from its merged cells.
 *
 * @author Yury Molchan
 */
class LogicalTableHelperTest {

    @Test
    void takesAMergedCellAsOneColumnOrRow() {
        var table = assertInstanceOf(LogicalTable.class,
                LogicalTableHelper.logicalTable(table(5, 4, region(0, 1, 0, 2), region(2, 0, 3, 0))));

        assertArrayEquals(new int[]{0, 1, 3, 4, 5}, table.getColumnOffset());
        assertArrayEquals(new int[]{0, 1, 2, 4}, table.getRowOffset());
    }

    @Test
    void aTableWithoutMergedCellsKeepsItsColumnsAndRows() {
        var table = assertInstanceOf(SimpleLogicalTable.class, LogicalTableHelper.logicalTable(table(3, 2)));

        assertEquals(3, table.getWidth());
        assertEquals(2, table.getHeight());
    }

    /** A cell may be merged with the cells beside the table. */
    @Test
    void aTableOfOneColumnHasOneLogicalColumn() {
        assertInstanceOf(SimpleLogicalTable.class,
                LogicalTableHelper.logicalTable(table(1, 2, region(0, 0, 0, 2))));

        var table = assertInstanceOf(LogicalTable.class,
                LogicalTableHelper.logicalTable(table(1, 3, region(0, 0, 1, 2))));
        assertArrayEquals(new int[]{0, 3}, table.getColumnOffset());
        assertArrayEquals(new int[]{0, 2, 3}, table.getRowOffset());
    }

    @Test
    void aTableOfOneRowHasOneLogicalRow() {
        assertInstanceOf(SimpleLogicalTable.class,
                LogicalTableHelper.logicalTable(table(2, 1, region(0, 0, 2, 0))));

        var table = assertInstanceOf(LogicalTable.class,
                LogicalTableHelper.logicalTable(table(3, 1, region(0, 0, 2, 1))));
        assertArrayEquals(new int[]{0, 2, 3}, table.getColumnOffset());
        assertArrayEquals(new int[]{0, 3}, table.getRowOffset());
    }

    @Test
    void readsEachCellOfTheFirstRowAndColumnOnce() {
        var read = new ArrayList<String>();
        var grid = DecisionTableHelper.createVirtualGrid();
        grid.addMergedRegion(region(0, 1, 0, 2));
        LogicalTableHelper.logicalTable(new GridTable(0, 0, 2, 3, grid) {
            @Override
            public ICell getCell(int column, int row) {
                read.add(column + ":" + row);
                return super.getCell(column, row);
            }
        });

        assertEquals(List.of("0:0", "1:0", "3:0", "0:0", "0:1", "0:2"), read);
    }

    private static GridRegion region(int top, int left, int bottom, int right) {
        return new GridRegion(top, left, bottom, right);
    }

    private static IGridTable table(int width, int height, GridRegion... merged) {
        var grid = DecisionTableHelper.createVirtualGrid();
        for (var region : merged) {
            grid.addMergedRegion(region);
        }
        return new GridTable(0, 0, height - 1, width - 1, grid);
    }
}
