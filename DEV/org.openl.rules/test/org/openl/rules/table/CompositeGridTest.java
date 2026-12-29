package org.openl.rules.table;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import org.openl.rules.dt.DecisionTableHelper;

/**
 * The merged regions of a grid composed of tables.
 *
 * @author Yury Molchan
 */
class CompositeGridTest {

    private static final int MERGES = 1_000;

    @Test
    void findsTheMergedRegionOfACellWithoutScanningAllRegions() {
        // A table of two columns whose first column merges every two rows, placed one row down on its sheet
        var sheet = DecisionTableHelper.createVirtualGrid();
        for (var i = 0; i < MERGES; i++) {
            sheet.setCellValue(0, 1 + 2 * i, "group " + i);
            sheet.setCellValue(1, 1 + 2 * i, i);
            sheet.setCellValue(1, 2 + 2 * i, -i);
            sheet.addMergedRegion(new GridRegion(1 + 2 * i, 0, 2 + 2 * i, 0));
        }
        var scanned = new AtomicInteger();
        var grid = new CompositeGrid(new IGridTable[]{new GridTable(1, 0, 2 * MERGES, 1, sheet)}, true) {
            @Override
            public IGridRegion getMergedRegion(int i) {
                scanned.incrementAndGet();
                return super.getMergedRegion(i);
            }
        };
        assertEquals(MERGES, grid.getNumberOfMergedRegions());
        scanned.set(0);

        for (var row = 0; row < 2 * MERGES; row++) {
            var region = grid.getRegionContaining(0, row);
            var top = row - row % 2;
            assertEquals(List.of(top, 0, top + 1, 0),
                    List.of(region.getTop(), region.getLeft(), region.getBottom(), region.getRight()),
                    "row " + row);
            assertEquals("group " + row / 2, grid.getCell(0, row).getTopLeftCellFromRegion().getStringValue());
            assertNull(grid.getRegionContaining(1, row));
        }

        // Reading 4,000 cells looked through the regions of the cell, not through all 1,000 regions each time
        assertTrue(scanned.get() < MERGES, "regions scanned: " + scanned.get());
    }

    /** A wide header does not add the cells to the right of a narrow table on the sheet. */
    @Test
    void completesANarrowTableWithBlankCells() {
        var headers = new VirtualGrid();
        headers.setCellValue(2, 0, "RET1");
        var sheet = new VirtualGrid();
        sheet.setCellValue(0, 0, "Rate");
        sheet.setCellValue(1, 0, "1");
        sheet.setCellValue(2, 0, "a cell of another table");
        var grid = new CompositeGrid(new IGridTable[]{new GridTable(0, 0, 0, 2, headers),
                new GridTable(0, 0, 0, 1, sheet)}, true);

        assertEquals("1", grid.getCell(1, 1).getStringValue());
        assertFalse(grid.isEmpty(1, 1));
        assertNull(grid.getCell(2, 1).getObjectValue());
        assertEquals(IGrid.CELL_TYPE_BLANK, grid.getCell(2, 1).getType());
        assertTrue(grid.isEmpty(2, 1));
    }

    @Test
    void readsEveryCellOfAPartOfATransposedTable() {
        var sheet = new VirtualGrid();
        for (var row = 0; row < 4; row++) {
            for (var column = 0; column < 2; column++) {
                sheet.setCellValue(column, row, column + ":" + row);
            }
        }
        sheet.addMergedRegion(new GridRegion(2, 1, 3, 1));
        var transposed = new GridTable(0, 0, 3, 1, sheet).transpose();
        assertEquals(new GridRegion(0, 0, 3, 1), transposed.getRegion(), "The location on the sheet does not change");
        // In the transposed table, the second column of the sheet is a row of four cells
        var part = transposed.getRow(1);
        assertEquals(new GridRegion(0, 1, 3, 1), part.getRegion());
        var grid = new CompositeGrid(new IGridTable[]{part}, true);

        assertEquals(4, grid.getWidth());
        assertEquals(1, grid.getHeight());
        assertEquals("1:0", grid.getCell(0, 0).getStringValue());
        assertEquals("1:1", grid.getCell(1, 0).getStringValue());
        assertEquals("1:2", grid.getCell(2, 0).getStringValue());
        assertEquals(2, grid.getCell(2, 0).getWidth());
        assertNull(grid.getRegionContaining(1, 0));
        assertEquals(new GridRegion(0, 2, 0, 3), grid.getRegionContaining(3, 0));
    }
}
