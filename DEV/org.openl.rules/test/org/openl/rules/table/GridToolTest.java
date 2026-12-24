package org.openl.rules.table;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import org.apache.poi.ss.usermodel.ClientAnchor;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.openl.rules.lang.xls.XlsSheetSourceCodeModule;
import org.openl.rules.lang.xls.XlsWorkbookSourceCodeModule;
import org.openl.rules.lang.xls.types.meta.MetaInfoWriter;
import org.openl.rules.table.xls.XlsSheetGridModel;
import org.openl.source.impl.URLSourceCodeModule;

/**
 * Rows laid down one after another in a table of B2:D9, its header merged across, a comment in B6 and every row
 * filled in a colour of its own. Its body may also merge C3:C4, C8:D8 or both.
 *
 * @author Yury Molchan
 */
class GridToolTest {

    private static final GridRegion TABLE = new GridRegion(1, 1, 8, 3);
    private static final int ROWS = 3;

    @TempDir
    Path tempDir;

    /**
     * The sheet looks as single-row inserts leave it: under the header, in the middle and under the last row of a
     * table; under a merge, which grows over the rows; under a row merged across, which every row takes; across a
     * merge and above one, which take the rows one at a time.
     */
    @ParameterizedTest
    @CsvSource({"0, ''", "3, ''", "7, ''", "2, C3:C4", "6, C8:D8", "1, C3:C4", "0, C3:C4", "2, C3:C4 C8:D8"})
    void laysTheRowsDownAsSingleRowInsertsWould(int afterRow, String merges) throws IOException {
        var file = workbook(merges);
        var metaInfo = mock(MetaInfoWriter.class);
        var oneAfterAnother = grid(file);
        GridTool.insertRowsOneAfterAnother(ROWS, afterRow, TABLE, oneAfterAnother, metaInfo)
                .doAction(new GridTable(TABLE, oneAfterAnother));

        var singleRows = grid(file);
        for (var row = 0; row < ROWS; row++) {
            var grown = new GridRegion(TABLE.getTop(), TABLE.getLeft(), TABLE.getBottom() + row, TABLE.getRight());
            GridTool.insertRows(1, afterRow + row, grown, singleRows, metaInfo)
                    .doAction(new GridTable(grown, singleRows));
        }

        assertEquals(look(singleRows), look(oneAfterAnother));
    }

    @Test
    void movesTheRowsUnderTheBlockOnce() throws IOException {
        var grid = spy(grid(workbook("")));

        GridTool.insertRowsOneAfterAnother(ROWS, 2, TABLE, grid, mock(MetaInfoWriter.class))
                .doAction(new GridTable(TABLE, grid));

        // Rows 5 to 9 move, three cells each, every cell once with its comment. Laying the rows down one at a time
        // would move them three times.
        verify(grid, times(5 * 3)).setCellComment(anyInt(), anyInt(), any(), any());
    }

    private Path workbook(String merges) throws IOException {
        var file = tempDir.resolve("table.xlsx");
        try (var workbook = new XSSFWorkbook(); var out = Files.newOutputStream(file)) {
            var sheet = workbook.createSheet();
            var colours = IndexedColors.values();
            for (var row = TABLE.getTop(); row <= TABLE.getBottom(); row++) {
                var style = workbook.createCellStyle();
                style.setFillForegroundColor(colours[8 + row].getIndex());
                style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
                var sheetRow = sheet.createRow(row);
                for (var column = TABLE.getLeft(); column <= TABLE.getRight(); column++) {
                    var cell = sheetRow.createCell(column);
                    cell.setCellValue(row == TABLE.getTop() ? "Datatype T" : "r" + row + "c" + column);
                    cell.setCellStyle(style);
                }
            }
            sheet.addMergedRegion(new CellRangeAddress(1, 1, 1, 3));
            for (var merge : merges.split(" ")) {
                if (!merge.isEmpty()) {
                    sheet.addMergedRegion(CellRangeAddress.valueOf(merge));
                }
            }
            var anchor = workbook.getCreationHelper().createClientAnchor();
            anchor.setAnchorType(ClientAnchor.AnchorType.DONT_MOVE_AND_RESIZE);
            var comment = sheet.createDrawingPatriarch().createCellComment(anchor);
            comment.setString(workbook.getCreationHelper().createRichTextString("note"));
            sheet.getRow(5).getCell(1).setCellComment(comment);
            workbook.write(out);
        }
        return file;
    }

    private static XlsSheetGridModel grid(Path file) {
        var workbook = new XlsWorkbookSourceCodeModule(new URLSourceCodeModule(file.toString()));
        return new XlsSheetGridModel(new XlsSheetSourceCodeModule(0, workbook));
    }

    /**
     * Every row and cell of the sheet with its value, its look and its comment, then the merged regions.
     *
     * <p>A style is read by what it sets, not by its index: the two ways create the same looks in another order.
     */
    private static String look(XlsSheetGridModel grid) {
        var sheet = (XSSFSheet) grid.getSheetSource().getSheet();
        var text = new StringBuilder();
        for (var row : sheet) {
            text.append("row ").append(row.getRowNum()).append(' ').append(row.getHeight()).append('\n');
            for (var cell : row) {
                text.append(look((XSSFCell) cell)).append('\n');
            }
        }
        return text.append(sheet.getMergedRegions()
                        .stream()
                        .map(CellRangeAddress::formatAsString)
                        .sorted()
                        .collect(Collectors.joining(" ")))
                .toString();
    }

    private static String look(XSSFCell cell) {
        var style = cell.getCellStyle();
        var styles = cell.getSheet().getWorkbook().getStylesSource();
        var xf = style.getCoreXf();
        var comment = cell.getCellComment();
        return String.join(" | ",
                cell.getAddress().formatAsString(),
                cell.getCellType().name(),
                cell.toString(),
                style.getDataFormatString(),
                style.getFont().getCTFont().xmlText(),
                styles.getFillAt((int) xf.getFillId()).getCTFill().xmlText(),
                styles.getBorderAt((int) xf.getBorderId()).getCTBorder().xmlText(),
                xf.isSetAlignment() ? xf.getAlignment().xmlText() : "",
                comment == null ? "" : comment.getAuthor() + ": " + comment.getString().getString());
    }

    @Test
    void theRowsOutsideABlockAreTheRowsAboveAndUnderIt() {
        var table = new GridRegion(10, 2, 15, 5);
        // a header row, two properties rows, three rows of the body
        assertEquals(List.of(new GridRegion(10, 2, 10, 5), new GridRegion(13, 2, 15, 5)),
                GridTool.outsideRows(table, 1, 2));
        // no block: the whole table
        assertEquals(List.of(table), GridTool.outsideRows(table, 0, 0));
        // a block at the bottom leaves the rows above it only
        assertEquals(List.of(new GridRegion(10, 2, 13, 5)), GridTool.outsideRows(table, 4, 2));
    }

    /**
     * A table in B2:C5 with no properties: the first one makes the table three columns wide, as a properties section
     * is.
     */
    @Test
    void widensATableOfTwoColumnsForItsFirstProperty() throws IOException {
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("Rules");
            sheet.createRow(1).createCell(1).setCellValue("Rules String hello()");
            sheet.addMergedRegion(CellRangeAddress.valueOf("B2:C2"));
            for (var row = 2; row <= 4; row++) {
                var cells = sheet.createRow(row);
                cells.createCell(1).setCellValue("left" + row);
                cells.createCell(2).setCellValue("right" + row);
            }
            var grid = XlsSheetGridModel.of(sheet);
            var table = new GridRegion(1, 1, 4, 2);

            GridTool.insertProp(table, grid, "state", "NY", mock(MetaInfoWriter.class))
                    .doAction(new GridTable(table, grid));

            assertEquals("properties", grid.getCell(1, 2).getStringValue());
            assertEquals("state", grid.getCell(2, 2).getStringValue());
            assertEquals("NY", grid.getCell(3, 2).getStringValue());
            assertEquals("left2", grid.getCell(1, 3).getStringValue());
            assertEquals("right2", grid.getCell(2, 3).getStringValue());
            assertEquals(new GridRegion(1, 1, 1, 3), grid.getCell(1, 1).getAbsoluteRegion());
            assertEquals(new GridRegion(3, 2, 3, 3), grid.getCell(2, 3).getAbsoluteRegion());
            assertEquals(new GridRegion(4, 2, 4, 3), grid.getCell(2, 4).getAbsoluteRegion());
        }
    }

    /**
     * A table in B2:D7 whose header is merged over two rows, B2:D3, and whose properties stand in B4:D5.
     */
    @Test
    void findsAndSetsThePropertyUnderAHeaderOfTwoRows() throws IOException {
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("Rules");
            sheet.createRow(1).createCell(1).setCellValue("Rules String hello()");
            sheet.addMergedRegion(CellRangeAddress.valueOf("B2:D3"));
            var lob = sheet.createRow(3);
            lob.createCell(1).setCellValue("properties");
            lob.createCell(2).setCellValue("lob");
            lob.createCell(3).setCellValue("auto");
            var state = sheet.createRow(4);
            state.createCell(2).setCellValue("state");
            state.createCell(3).setCellValue("CA");
            sheet.addMergedRegion(CellRangeAddress.valueOf("B4:B5"));
            sheet.createRow(6).createCell(1).setCellValue("RET1");
            var grid = XlsSheetGridModel.of(sheet);
            var table = new GridRegion(1, 1, 6, 3);

            assertEquals(4, GridTool.getPropertyRowIndex(table, grid, "state"));
            GridTool.insertProp(table, grid, "state", "NY", mock(MetaInfoWriter.class))
                    .doAction(new GridTable(table, grid));
            assertEquals("NY", grid.getCell(3, 4).getStringValue());
        }
    }
}
