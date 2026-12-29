package org.openl.rules.table;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import org.openl.rules.dt.DecisionTableColumnHeaders;
import org.openl.rules.lang.xls.XlsHelper;

/**
 * @author Yury Molchan
 */
class VirtualGridTest {

    @Test
    void keepsEveryValueAsItsText() {
        var grid = new VirtualGrid();
        grid.setCellValue(2, 1, "Integer age");
        grid.setCellValue(0, 0, DecisionTableColumnHeaders.RULE);
        grid.setCellValue(1, 0, 42);
        grid.setCellValue(1, 0, null);

        assertEquals("Integer age", grid.getCell(2, 1).getStringValue());
        assertEquals("Integer age", grid.getCell(2, 1).getObjectValue());
        assertEquals(IGrid.CELL_TYPE_STRING, grid.getCell(2, 1).getType());
        assertEquals("RULE", grid.getCell(0, 0).getStringValue());
        assertNull(grid.getCell(1, 0).getStringValue());
        assertEquals(IGrid.CELL_TYPE_BLANK, grid.getCell(1, 0).getType());
        assertNull(grid.getCell(7, 7).getObjectValue());
        assertNull(grid.getCell(2, 1).getStyle());
    }

    @Test
    void tellsWhereItsCellsEnd() {
        var grid = new VirtualGrid();
        assertEquals(-1, grid.getMaxRowIndex());
        assertEquals(-1, grid.getMaxColumnIndex(0));

        grid.setCellValue(3, 2, " ");
        grid.setCellValue(1, 2, "C1");

        assertEquals(2, grid.getMaxRowIndex());
        assertEquals(3, grid.getMaxColumnIndex(2));
        assertEquals(-1, grid.getMaxColumnIndex(0));
        assertEquals(0, grid.getMinRowIndex());
        assertEquals(0, grid.getMinColumnIndex(2));
        assertTrue(grid.isEmpty(3, 2));
        assertTrue(grid.isEmpty(0, 2));
        assertTrue(grid.isEmpty(9, 9));
        assertFalse(grid.isEmpty(1, 2));
    }

    @Test
    void readsACellOfAMergedRangeAsItsTopLeftCell() {
        var grid = new VirtualGrid();
        grid.setCellValue(1, 0, "C1");
        var range = new GridRegion(0, 1, 1, 3);
        grid.addMergedRegion(range);

        assertEquals(1, grid.getNumberOfMergedRegions());
        assertSame(range, grid.getMergedRegion(0));
        var covered = grid.getCell(3, 1);
        assertEquals("C1", covered.getStringValue());
        assertSame(range, covered.getRegion());
        assertEquals(1, covered.getWidth());
        assertEquals(1, covered.getHeight());
        var topLeft = covered.getTopLeftCellFromRegion();
        assertEquals(1, topLeft.getColumn());
        assertEquals(0, topLeft.getRow());
        assertEquals(3, topLeft.getWidth());
        assertEquals(2, topLeft.getHeight());
        assertSame(range, topLeft.getAbsoluteRegion());
    }

    /** Only the first cell of a merged header has a text, but the header takes the full range. */
    @Test
    void endsItsRowsWhereTheirMergedRangesEnd() {
        var grid = new VirtualGrid();
        grid.setCellValue(2, 0, "RET1");
        grid.addMergedRegion(new GridRegion(0, 2, 1, 4));

        assertEquals(4, grid.getMaxColumnIndex(0));
        assertEquals(4, grid.getMaxColumnIndex(1));
        assertEquals(1, grid.getMaxRowIndex());
        assertEquals("RET1", grid.getCell(4, 0).getStringValue());

        grid.setCellValue(6, 0, "RET2");
        grid.addMergedRegion(new GridRegion(0, 5, 0, 6));
        grid.addMergedRegion(new GridRegion(0, 0, 0, 1));

        assertEquals(6, grid.getMaxColumnIndex(0));
        assertFalse(grid.isEmpty(6, 0));
    }

    /** A cell the engine wrote has no place in a file: its address is the one of the table under it. */
    @Test
    void givesTheAddressOfTheRealTableForItsCellsInAComposedTable() {
        var headers = new VirtualGrid();
        headers.setCellValue(0, 0, "C1");
        headers.setCellValue(1, 0, "RET1");
        var sheet = new SheetOfAFile();
        var real = new GridTable(0, 0, 0, 1, sheet);
        var composed = new CompositeGrid(new IGridTable[]{new GridTable(0, 0, 0, 1, headers), real}, true);

        assertTrue(headers.getUri().startsWith(XlsHelper.VIRTUAL_WORKBOOK_URI_PREFIX));
        assertEquals("C1", composed.getCell(0, 0).getStringValue());
        assertEquals("Age", composed.getCell(0, 1).getStringValue());
        assertEquals("rules.xlsx?sheet=Rates&range=A1:B1", composed.getRangeUri(0, 0, 1, 0));
        assertEquals("rules.xlsx?sheet=Rates&cell=B1", composed.getRangeUri(1, 0, 1, 0));
        assertEquals("rules.xlsx?sheet=Rates&cell=B1", composed.getRangeUri(1, 1, 1, 1));
    }

    /** A grid of one row, {@code Age} and {@code Rate}, that has an address in a file. */
    private static final class SheetOfAFile extends TextGrid {

        private static final String[] ROW = {"Age", "Rate"};

        @Override
        protected String valueAt(int column, int row) {
            return row == 0 && column < ROW.length ? ROW[column] : null;
        }

        @Override
        public int getMaxColumnIndex(int row) {
            return ROW.length - 1;
        }

        @Override
        public int getMaxRowIndex() {
            return 0;
        }

        @Override
        public IGridRegion getMergedRegion(int i) {
            throw new IndexOutOfBoundsException(i);
        }

        @Override
        public int getNumberOfMergedRegions() {
            return 0;
        }

        @Override
        public String getUri() {
            return "rules.xlsx?sheet=Rates";
        }
    }
}
