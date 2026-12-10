package org.openl.excel.grid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.excel.parser.MergedCell;
import org.openl.excel.parser.SheetDescriptor;
import org.openl.rules.lang.xls.TestWorkbooks;
import org.openl.rules.lang.xls.XlsSheetSourceCodeModule;
import org.openl.rules.lang.xls.XlsWorkbookSourceCodeModule;
import org.openl.rules.table.IGridRegion;
import org.openl.rules.table.IGridTable;
import org.openl.source.impl.PathSourceCodeModule;

/**
 * A sheet is read as a rectangle as wide as its widest row; the empty cells ending its rows are not kept.
 *
 * @author Yury Molchan
 */
class ParsedGridTest {

    @TempDir
    Path folder;

    @Test
    void aTableUnderAWiderOneIsAsWideAsItsOwnCells() throws IOException {
        Object[][] cells = {
                {"Data", "a", "b", "c"},
                {null, null, null, null},
                {"Narrow", null, null, null},
                {"Table", null, null, null}};

        var grid = parse(cells);

        assertEquals("[0:0-0:3, 2:0-3:0]", Arrays.toString(regionsOf(grid.getTables())));
        assertEquals(3, grid.getMaxColumnIndex(0));
        assertEquals(0, grid.getMaxColumnIndex(2), "a row ends with its last cell that holds anything");
        assertNotNull(grid.getCell(3, 3).getStyle(), "a cell of the sheet keeps its style although it is empty");
        assertNull(grid.getCell(4, 3).getStyle(), "a cell beyond the sheet has none");
    }

    @Test
    void aCellMergedDownFromAnEmptyCellEndingItsRowIsOneRegion() throws IOException {
        Object[][] cells = {
                {"Top", null},
                {"Bottom", MergedCell.MERGE_WITH_UP}};

        var grid = parse(cells);

        assertEquals(1, grid.getNumberOfMergedRegions());
        assertEquals("0:1-1:1", print(grid.getMergedRegion(0)));
        assertNull(grid.getCell(1, 1).getObjectValue());
    }

    private ParsedGrid parse(Object[][] cells) throws IOException {
        var file = TestWorkbooks.writeOneCell(folder);
        var workbook = new XlsWorkbookSourceCodeModule(new PathSourceCodeModule(file));
        var sheetSource = new XlsSheetSourceCodeModule(0, workbook);
        // A sheet the parser answers for: it begins at 0:0.
        return new ParsedGrid(file.toString(), sheetSource, mock(SheetDescriptor.class), cells, false);
    }

    private static String[] regionsOf(IGridTable[] tables) {
        return Arrays.stream(tables).map(IGridTable::getRegion).map(ParsedGridTest::print).toArray(String[]::new);
    }

    private static String print(IGridRegion region) {
        return region.getTop() + ":" + region.getLeft() + "-" + region.getBottom() + ":" + region.getRight();
    }
}
