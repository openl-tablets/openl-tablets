package org.openl.rules.table.xls;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.AreaReference;
import org.apache.poi.ss.util.CellAddress;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.rules.table.IGridRegion;

/**
 * Where a new table is placed on a sheet, and how the rows of a sheet move down to make room for a table growing.
 */
class NewTablePlaceTest {

    private XSSFWorkbook workbook;
    private Sheet sheet;
    private XlsSheetGridModel grid;

    @BeforeEach
    void setUp() {
        workbook = new XSSFWorkbook();
        sheet = workbook.createSheet("Rules");
        grid = XlsSheetGridModel.of(sheet);
    }

    @AfterEach
    void tearDown() throws IOException {
        workbook.close();
    }

    @Test
    void startsAtB2OnAnEmptySheet() {
        assertEquals("B2:C4", a1(grid.findEmptyRect(2, 3)));
    }

    @Test
    void goesUnderTheLowestTableInItsColumnAfterAnEmptyRow() {
        write(2, 2, "Datatype First");
        write(3, 2, "String", "name");
        write(6, 2, "Datatype Second");
        write(7, 2, "String", "code");

        // C10: the row 9 is left empty under C7:D8
        assertEquals("C10:D12", a1(grid.findEmptyRect(2, 3)));
    }

    @Test
    void takesNoStyledEmptyRowForATable() {
        write(2, 3, "Datatype First");
        write(3, 3, "String", "name");
        // Excel keeps a row it formatted, its height or its fill, although the row holds nothing
        sheet.createRow(999).setHeightInPoints(30);
        sheet.getRow(999).createCell(3).setCellStyle(workbook.createCellStyle());

        assertEquals("D6:D6", a1(grid.findEmptyRect(1, 1)));
    }

    @Test
    void followsTheLeftOfTwoTablesEndingOnOneRow() {
        write(1, 1, "Datatype Left");
        write(2, 1, "String", "name");
        sheet.getRow(1).createCell(6).setCellValue("Datatype Right");
        sheet.getRow(2).createCell(6).setCellValue("String");
        sheet.getRow(2).createCell(7).setCellValue("code");

        assertEquals("B5:B5", a1(grid.findEmptyRect(1, 1)));
    }

    @Test
    void staysUnderAnEmptyMergedRegionAndACommentBelowTheLowestTable() {
        write(2, 2, "Datatype First");
        write(3, 2, "String", "name");
        // a banner merged over an empty row, and a note on a cell holding nothing, under the table
        sheet.addMergedRegion(new CellRangeAddress(6, 6, 1, 5));
        var anchor = workbook.getCreationHelper().createClientAnchor();
        var note = sheet.createDrawingPatriarch().createCellComment(anchor);
        note.setString(workbook.getCreationHelper().createRichTextString("note"));
        note.setAddress(9, 2);

        assertEquals("C12:D12", a1(grid.findEmptyRect(2, 1)));
    }

    @Test
    void startsInColumnBWhenTooWideForTheColumnOfTheLowestTable() {
        var lastColumn = SpreadsheetVersion.EXCEL2007.getLastColumnIndex();
        write(2, lastColumn - 1, "Datatype Right");

        assertEquals("B5:D5", a1(grid.findEmptyRect(3, 1)));
    }

    @Test
    void findsNoPlacePastTheEndOfTheSheet() {
        var lastRow = SpreadsheetVersion.EXCEL2007.getLastRowIndex();
        write(lastRow - 1, 1, "Datatype Last");

        assertNull(grid.findEmptyRect(1, 1));
    }

    @Test
    void movesTheRowsWithTheirMergesAndTheFormulasReferringToThem() {
        write(1, 1, "Data Person people");
        write(2, 1, "name", "age");
        sheet.addMergedRegion(new CellRangeAddress(1, 1, 1, 2));
        var other = workbook.createSheet("Other");
        other.createRow(0).createCell(0).setCellFormula("Rules!C3");

        assertTrue(grid.moveRows(1, 2));

        assertEquals("Data Person people", sheet.getRow(3).getCell(1).getStringCellValue());
        assertEquals("age", sheet.getRow(4).getCell(2).getStringCellValue());
        assertEquals("B4:C4", a1(grid.getRegionStartingAt(1, 3)));
        assertNull(grid.getRegionStartingAt(1, 1));
        assertTrue(grid.isEmpty(1, 1));
        assertEquals("Rules!C5", other.getRow(0).getCell(0).getCellFormula());
    }

    @Test
    void movesTheDataValidationsWithTheRows() {
        write(1, 1, "Data Person people");
        write(2, 1, "name", "kind");
        write(3, 1, "Ann", "A");
        var helper = sheet.getDataValidationHelper();
        // a list below the moved rows, and one running from above them into them
        sheet.addValidationData(helper.createValidation(helper.createExplicitListConstraint(new String[]{"A", "B"}),
                new CellRangeAddressList(3, 4, 2, 2)));
        sheet.addValidationData(helper.createValidation(helper.createExplicitListConstraint(new String[]{"C"}),
                new CellRangeAddressList(0, 3, 4, 4)));

        assertTrue(grid.moveRows(2, 2));

        var ranges = sheet.getDataValidations()
                .stream()
                .map(validation -> validation.getRegions().getCellRangeAddresses()[0].formatAsString())
                .sorted()
                .toList();
        assertEquals(List.of("C6:C7", "E1:E6"), ranges);
    }

    @Test
    void endsAMovedDataValidationAtTheLastRowOfTheSheet() {
        write(1, 1, "Datatype Person");
        write(4, 1, "Datatype Other");
        var lastRow = SpreadsheetVersion.EXCEL2007.getLastRowIndex();
        var helper = sheet.getDataValidationHelper();
        // a list chosen down to the end of the sheet
        sheet.addValidationData(helper.createValidation(helper.createExplicitListConstraint(new String[]{"A"}),
                new CellRangeAddressList(3, lastRow, 2, 2)));

        assertTrue(grid.moveRows(3, 2));

        var range = sheet.getDataValidations().getFirst().getRegions().getCellRangeAddresses()[0];
        assertEquals(5, range.getFirstRow());
        assertEquals(lastRow, range.getLastRow());
    }

    @Test
    void keepsAValidationOfWholeColumnsAndMovesOneOfWholeRows() {
        write(1, 1, "Datatype Person");
        write(4, 1, "Datatype Other");
        var helper = sheet.getDataValidationHelper();
        var list = helper.createExplicitListConstraint(new String[]{"A"});
        sheet.addValidationData(helper.createValidation(list, new CellRangeAddressList(-1, -1, 4, 4)));
        sheet.addValidationData(helper.createValidation(list, new CellRangeAddressList(4, 4, -1, -1)));

        assertTrue(grid.moveRows(3, 2));

        var ranges = sheet.getDataValidations()
                .stream()
                .map(validation -> validation.getRegions().getCellRangeAddresses()[0].formatAsString())
                .sorted()
                .toList();
        assertEquals(List.of("7:7", "E:E"), ranges);
    }

    @Test
    void keepsTheRowsReachedByAnExcelTableOrAnAutoFilter() throws IOException {
        write(1, 1, "Datatype Person");
        write(4, 1, "Name", "Age");
        write(5, 1, "Ann", "20");
        var xlsx = (XSSFSheet) sheet;
        xlsx.createTable(new AreaReference("B5:C6", SpreadsheetVersion.EXCEL2007));

        assertFalse(grid.moveRows(3, 2));

        try (var other = new XSSFWorkbook()) {
            var filtered = other.createSheet("Rules");
            filtered.createRow(1).createCell(1).setCellValue("Datatype Person");
            filtered.createRow(4).createCell(1).setCellValue("Name");
            filtered.setAutoFilter(CellRangeAddress.valueOf("B5:B6"));

            assertFalse(XlsSheetGridModel.of(filtered).moveRows(3, 2));
        }
    }

    @Test
    void movesNoRowUpOverRowsHoldingSomething() {
        write(1, 1, "Datatype Person");
        write(3, 1, "Datatype Other");
        write(5, 1, "Datatype Last");

        // the rows 4 and 5 it would move over hold the table Other
        assertFalse(grid.moveRows(5, -2));

        assertEquals("Datatype Other", sheet.getRow(3).getCell(1).getStringCellValue());
        assertEquals("Datatype Last", sheet.getRow(5).getCell(1).getStringCellValue());
    }

    @Test
    void givesBackTheRowsItMovedDown() {
        write(1, 1, "Datatype Person");
        write(4, 1, "Datatype Other");
        var helper = sheet.getDataValidationHelper();
        sheet.addValidationData(helper.createValidation(helper.createExplicitListConstraint(new String[]{"A"}),
                new CellRangeAddressList(4, 4, 1, 1)));

        assertTrue(grid.moveRows(3, 3));
        assertTrue(grid.moveRows(6, -3));

        assertEquals("Datatype Other", sheet.getRow(4).getCell(1).getStringCellValue());
        var range = sheet.getDataValidations().getFirst().getRegions().getCellRangeAddresses()[0];
        assertEquals("B5", range.formatAsString());
    }

    @Test
    void movesACommentOfARowHoldingNothingElseAndAMergedRegionBelowTheLastRow() {
        write(1, 1, "Datatype Person");
        write(4, 1, "Datatype Other");
        var anchor = workbook.getCreationHelper().createClientAnchor();
        var note = sheet.createDrawingPatriarch().createCellComment(anchor);
        note.setString(workbook.getCreationHelper().createRichTextString("note"));
        note.setAddress(6, 4);
        sheet.addMergedRegion(new CellRangeAddress(8, 8, 1, 3));

        assertTrue(grid.moveRows(3, 2));

        assertNull(sheet.getCellComment(new CellAddress(6, 4)));
        assertEquals("note", sheet.getCellComment(new CellAddress(8, 4)).getString().getString());
        assertEquals("B11:D11", sheet.getMergedRegion(0).formatAsString());
    }

    @Test
    void keepsTheRowsHoldingAnArrayFormula() {
        write(1, 1, "Datatype Person");
        write(4, 1, "Datatype Other");
        write(5, 1, "1");
        sheet.setArrayFormula("B6*2", CellRangeAddress.valueOf("C6"));

        assertFalse(grid.moveRows(3, 2));

        assertEquals("B6*2", sheet.getRow(5).getCell(2).getCellFormula());
    }

    @Test
    void keepsTheRowsOfASheetWithTheCellExtensionsOfExcel2010() {
        write(1, 1, "Datatype Person");
        write(4, 1, "Datatype Other");
        var extensions = ((XSSFSheet) sheet).getCTWorksheet().addNewExtLst();
        // the data validations Excel 2010 keeps apart, such as a list on another sheet
        extensions.addNewExt().setUri("{CCE6A557-97BC-4b89-ADB6-D9C93CAAB3DF}");

        assertFalse(grid.moveRows(3, 2));
        assertEquals("Datatype Other", sheet.getRow(4).getCell(1).getStringCellValue());
    }

    @Test
    void keepsTheRowsOfAnXlsSheetWhoseDataValidationsReachThem() throws IOException {
        try (var xls = new HSSFWorkbook()) {
            var rules = xls.createSheet("Rules");
            rules.createRow(1).createCell(1).setCellValue("Datatype Person");
            rules.createRow(4).createCell(1).setCellValue("Datatype Other");
            rules.createRow(8).createCell(1).setCellValue("Datatype Last");
            var helper = rules.getDataValidationHelper();
            rules.addValidationData(helper.createValidation(helper.createExplicitListConstraint(new String[]{"A"}),
                    new CellRangeAddressList(5, 6, 1, 1)));
            var xlsGrid = XlsSheetGridModel.of(rules);

            assertFalse(xlsGrid.moveRows(3, 2));
            assertEquals("Datatype Other", rules.getRow(4).getCell(1).getStringCellValue());
            // rows under every validation move
            assertTrue(xlsGrid.moveRows(7, 2));
            assertEquals("Datatype Last", rules.getRow(10).getCell(1).getStringCellValue());
        }
    }

    @Test
    void leavesASheetWithNoRowsToMoveAsItIs() {
        write(1, 1, "Datatype Only");

        assertTrue(grid.moveRows(5, 2));

        assertEquals("Datatype Only", sheet.getRow(1).getCell(1).getStringCellValue());
        assertEquals(1, sheet.getLastRowNum());
    }

    @Test
    void movesNoRowPastTheEndOfTheSheet() {
        var lastRow = SpreadsheetVersion.EXCEL2007.getLastRowIndex();
        write(lastRow - 1, 1, "Datatype Last");

        assertFalse(grid.moveRows(lastRow - 1, 2));

        assertEquals("Datatype Last", sheet.getRow(lastRow - 1).getCell(1).getStringCellValue());
    }

    private static @Nullable String a1(@Nullable IGridRegion region) {
        return region == null ? null : XlsUtil.xlsCellPresentation(region.getLeft(), region.getTop()) + ":"
                + XlsUtil.xlsCellPresentation(region.getRight(), region.getBottom());
    }

    private void write(int row, int column, String... values) {
        var sheetRow = sheet.getRow(row) == null ? sheet.createRow(row) : sheet.getRow(row);
        for (var i = 0; i < values.length; i++) {
            sheetRow.createCell(column + i).setCellValue(values[i]);
        }
    }
}
