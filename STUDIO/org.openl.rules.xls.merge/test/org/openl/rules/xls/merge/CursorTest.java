package org.openl.rules.xls.merge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;

import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

/**
 * @author Yury Molchan
 */
class CursorTest {

    /** A cell is found in the merged region that covers it, whether the region spans a few rows or a whole column. */
    @Test
    void findsTheMergedRegionOfACell() throws IOException {
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet();
            var header = CellRangeAddress.valueOf("A1:C1");
            var block = CellRangeAddress.valueOf("B3:C5");
            var column = new CellRangeAddress(0, 1_048_575, 4, 4);
            sheet.addMergedRegion(header);
            sheet.addMergedRegion(block);
            sheet.addMergedRegion(column);
            var cursor = new Cursor(workbook, sheet);

            assertEquals(header, cursor.getMergedRegion(0, 2));
            assertEquals(block, cursor.getMergedRegion(3, 1));
            assertEquals(block, cursor.getMergedRegion(4, 2));
            assertEquals(column, cursor.getMergedRegion(0, 4));
            assertEquals(column, cursor.getMergedRegion(1_000_000, 4));
            assertNull(cursor.getMergedRegion(1, 0));
            assertNull(cursor.getMergedRegion(3, 0));
            assertNull(cursor.getMergedRegion(5, 1));
            assertNull(cursor.getMergedRegion(0, 3));
        }
    }
}
