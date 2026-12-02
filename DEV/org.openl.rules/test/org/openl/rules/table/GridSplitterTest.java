package org.openl.rules.table;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.Test;

import org.openl.rules.table.xls.XlsSheetGridModel;

class GridSplitterTest {

    @AutoClose
    private final XSSFWorkbook workbook = new XSSFWorkbook();

    @Test
    void readsTheWholeBlockFromItsCorner() {
        var read = tableAt(new String[][]{
                {"Datatype Greeting", null, null},
                {"String", "code", "alpha"},
                {null, null, "beta"},
                {"int", "hour", "gamma"}
        });

        assertEquals(new GridRegion(0, 0, 3, 2), read);
    }

    @Test
    void endsAtARowWithNothingUnderTheHeader() {
        // The header fills one cell, and the next row holds nothing under it, so the table ends at the header.
        var read = tableAt(new String[][]{
                {"Datatype Greeting", null, null},
                {null, "code", "alpha"},
                {"int", "hour", "gamma"}
        });

        assertEquals(new GridRegion(0, 0, 0, 0), read);
    }

    @Test
    void keepsARowWithNothingUnderTheHeaderOnceARowAboveWidensTheTable() {
        var read = tableAt(new String[][]{
                {"Datatype Greeting", null, null},
                {"String", "code", "alpha"},
                {null, "text", "beta"}
        });

        assertEquals(new GridRegion(0, 0, 2, 2), read);
    }

    @Test
    void endsAtABlankRow() {
        var read = tableAt(new String[][]{
                {"Datatype Greeting", null, null},
                {"String", "code", "alpha"},
                {null, null, null},
                {"int", "hour", "gamma"}
        });

        assertEquals(new GridRegion(0, 0, 1, 2), read);
    }

    @Test
    void startsAtTheFirstValueOfTheTopRowAndWidensToAnEmptyCorner() {
        // The second row reaches left of the header, so the table takes in the empty cell left of it.
        var grid = grid(new String[][]{
                {null, "Datatype Greeting", null},
                {"String", "code", "alpha"}
        });

        assertEquals(new GridRegion(0, 0, 1, 2), GridSplitter.tableAt(grid, new GridRegion(0, 0, 1, 2)));
        assertEquals(new GridRegion(0, 0, 1, 2), new GridSplitter(grid).split()[0].getRegion());
    }

    @Test
    void findsNoTableInAnAreaWhoseTopRowHoldsNoValue() {
        var grid = grid(new String[][]{{null, "code"}});

        assertNull(GridSplitter.tableAt(grid, new GridRegion(0, 0, 0, 0)));
    }

    /** The table read in the area of the first ten rows and columns of a grid laid out of the cells. */
    private @Nullable IGridRegion tableAt(@Nullable String[][] cells) {
        return GridSplitter.tableAt(grid(cells), new GridRegion(0, 0, 9, 9));
    }

    private IGrid grid(@Nullable String[][] cells) {
        var sheet = workbook.createSheet();
        for (var r = 0; r < cells.length; r++) {
            var row = sheet.createRow(r);
            for (var c = 0; c < cells[r].length; c++) {
                if (cells[r][c] != null) {
                    row.createCell(c).setCellValue(cells[r][c]);
                }
            }
        }
        return XlsSheetGridModel.of(sheet);
    }
}
