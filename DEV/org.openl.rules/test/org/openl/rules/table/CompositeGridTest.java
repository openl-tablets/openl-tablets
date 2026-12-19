package org.openl.rules.table;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
}
