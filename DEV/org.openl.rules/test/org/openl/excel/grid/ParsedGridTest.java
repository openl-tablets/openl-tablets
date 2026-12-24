package org.openl.excel.grid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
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

    /**
     * Regions of any size and place, a mark that leads nowhere included, are those a walk from every merged cell to
     * its top left one finds, in the order of the cells.
     */
    @Test
    void findsTheRegionsAWalkFromEveryMergedCellFinds() throws IOException {
        var random = new Random(42);
        for (var round = 0; round < 50; round++) {
            var cells = new Object[1 + random.nextInt(8)][];
            var width = 1 + random.nextInt(8);
            for (var i = 0; i < cells.length; i++) {
                cells[i] = random.ints(width, 0, 6).mapToObj(n -> switch (n) {
                    case 0 -> null;
                    case 1 -> "a";
                    case 2, 3 -> MergedCell.MERGE_WITH_LEFT;
                    default -> MergedCell.MERGE_WITH_UP;
                }).toArray();
            }
            var expected = walk(cells);

            var grid = parse(cells);

            assertEquals(expected, IntStream.range(0, grid.getNumberOfMergedRegions())
                    .mapToObj(grid::getMergedRegion).map(ParsedGridTest::print).toList());
        }
    }

    /** Walks from every merged cell to the left and up, and from there down and to the right. */
    private static List<String> walk(Object[][] cells) {
        var regions = new LinkedHashSet<String>();
        for (var i = 0; i < cells.length; i++) {
            for (var j = 0; j < cells[i].length; j++) {
                if (cells[i][j] instanceof MergedCell) {
                    var top = i;
                    var left = j;
                    while (left > 0 && cells[top][left] == MergedCell.MERGE_WITH_LEFT) {
                        left--;
                    }
                    while (top > 0 && cells[top][left] == MergedCell.MERGE_WITH_UP) {
                        top--;
                    }
                    var bottom = top;
                    var right = left;
                    while (bottom < cells.length - 1 && cells[bottom + 1][right] == MergedCell.MERGE_WITH_UP) {
                        bottom++;
                    }
                    while (right < cells[bottom].length - 1 && cells[bottom][right + 1] == MergedCell.MERGE_WITH_LEFT) {
                        right++;
                    }
                    regions.add(top + ":" + left + "-" + bottom + ":" + right);
                }
            }
        }
        return List.copyOf(regions);
    }

    /** A walk from every cell of the region to its top left one would take minutes. */
    @Test
    @Timeout(20)
    void findsARegionOfMillionsOfCells() throws IOException {
        var cells = new Object[20_000][100];
        for (var row : cells) {
            Arrays.fill(row, MergedCell.MERGE_WITH_LEFT);
            row[0] = MergedCell.MERGE_WITH_UP;
        }
        cells[0][0] = "Title";

        var grid = parse(cells);

        assertEquals(1, grid.getNumberOfMergedRegions());
        assertEquals("0:0-19999:99", print(grid.getMergedRegion(0)));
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
