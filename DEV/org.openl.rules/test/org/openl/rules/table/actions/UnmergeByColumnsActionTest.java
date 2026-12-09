package org.openl.rules.table.actions;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;

import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import org.openl.rules.table.GridRegion;
import org.openl.rules.table.GridTable;
import org.openl.rules.table.xls.XlsSheetGridModel;

/**
 * @author Yury Molchan
 */
class UnmergeByColumnsActionTest {

    @Test
    void unmergesARowWithoutMergingItsCells() throws IOException {
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("Rules");
            sheet.addMergedRegion(CellRangeAddress.valueOf("A1:C1"));
            var grid = XlsSheetGridModel.of(sheet);

            new UnmergeByColumnsAction(new GridRegion(0, 0, 0, 2)).doAction(new GridTable(0, 0, 0, 2, grid));

            assertEquals(0, sheet.getNumMergedRegions());
            assertEquals(0, grid.getNumberOfMergedRegions());
        }
    }

    @Test
    void splitsAMergeOfSeveralRowsIntoColumns() throws IOException {
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("Rules");
            sheet.addMergedRegion(CellRangeAddress.valueOf("A1:B2"));
            var grid = XlsSheetGridModel.of(sheet);

            new UnmergeByColumnsAction(new GridRegion(0, 0, 1, 1)).doAction(new GridTable(0, 0, 1, 1, grid));

            assertEquals(2, sheet.getNumMergedRegions());
            assertEquals("A1:A2", sheet.getMergedRegion(0).formatAsString());
            assertEquals("B1:B2", sheet.getMergedRegion(1).formatAsString());
        }
    }
}
