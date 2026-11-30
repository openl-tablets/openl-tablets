package org.openl.rules.table.actions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.intThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.io.IOException;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.rules.lang.xls.types.meta.EmptyMetaInfoWriter;
import org.openl.rules.table.GridTable;
import org.openl.rules.table.IGridRegion;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.xls.XlsSheetGridModel;
import org.openl.rules.table.xls.XlsUtil;

/**
 * A table growing by rows stays where it stands: it grows into the empty rows under it while one is left above the
 * next table, and then the rows under it move down, so the tables below keep their distance to it. The edited table
 * stands in C2:D4, and the next one in C7:D8, two empty rows under it.
 */
class TableGrowsInPlaceTest {

    private XSSFWorkbook workbook;
    private Sheet sheet;
    private XlsSheetGridModel grid;
    private IGridTable edited;

    @BeforeEach
    void setUp() {
        workbook = new XSSFWorkbook();
        sheet = workbook.createSheet("Rules");
        write(1, 2, "Datatype Edited");
        write(2, 2, "String", "code");
        write(3, 2, "String", "text");
        write(6, 2, "Datatype Below");
        write(7, 2, "String", "name");
        grid = XlsSheetGridModel.of(sheet);
        edited = new GridTable(1, 2, 3, 3, grid);
    }

    @AfterEach
    void tearDown() throws IOException {
        workbook.close();
    }

    @Test
    void movesTheTablesBelowDownByTheRowsAdded() {
        insertRowsAtTheEnd(2);

        assertEquals("C2:D6", a1(edited.getRegion()));
        // The rows 7 and 8 are still empty between the tables
        assertEquals("Datatype Below", value(8, 2));
        assertEquals("name", value(9, 3));
    }

    @Test
    void keepsAnEmptyRowAboveTheTablesBelowForEveryRowAddedOneByOne() {
        var otherTables = new OtherTables(edited);
        for (var row = 0; row < 3; row++) {
            new UndoableInsertRowsAction(1, edited.getHeight(), EmptyMetaInfoWriter.getInstance(), otherTables)
                    .doAction(edited);
        }

        assertEquals("C2:D7", a1(edited.getRegion()));
        // the first row takes an empty row of the two, the next ones move the rows below
        assertEquals("Datatype Below", value(8, 2));
    }

    @Test
    void movesTheRowsOnceForRowsAddedOneByOneAndGivesBackTheRowsNotTaken() {
        var otherTables = new OtherTables(edited);
        // the edit expects four rows, and adds two
        otherTables.holdRowsBelow(4);
        assertEquals("Datatype Below", value(10, 2));
        for (var row = 0; row < 2; row++) {
            new UndoableInsertRowsAction(1, edited.getHeight(), EmptyMetaInfoWriter.getInstance(), otherTables)
                    .doAction(edited);
        }
        assertEquals("Datatype Below", value(10, 2));

        otherTables.releaseRowsBelow();

        assertEquals("C2:D6", a1(edited.getRegion()));
        assertEquals("Datatype Below", value(8, 2));
        // released once: nothing more is given back
        otherTables.releaseRowsBelow();
        assertEquals("Datatype Below", value(8, 2));
    }

    @Test
    void movesTheRowsOnceWhileTheHeldRowsLastThoughOneEmptyRowWasLeft() {
        // the table below stands one empty row under the edited one
        sheet.shiftRows(6, 7, -1);
        grid = spy(XlsSheetGridModel.of(sheet));
        edited = new GridTable(1, 2, 3, 3, grid);
        var otherTables = new OtherTables(edited);

        otherTables.holdRowsBelow(2);
        for (var row = 0; row < 2; row++) {
            new UndoableInsertRowsAction(1, edited.getHeight(), EmptyMetaInfoWriter.getInstance(), otherTables)
                    .doAction(edited);
        }
        otherTables.releaseRowsBelow();

        verify(grid, times(1)).moveRows(anyInt(), intThat(offset -> offset > 0));
        verify(grid, never()).moveRows(anyInt(), intThat(offset -> offset < 0));
        assertEquals("C2:D6", a1(edited.getRegion()));
        assertEquals("Datatype Below", value(7, 2));
    }

    @Test
    void asksTheSheetToMoveItsRowsOnceWhenItRefuses() {
        // the data validations Excel 2010 keeps apart cannot follow moved rows
        ((XSSFSheet) sheet).getCTWorksheet().addNewExtLst().addNewExt()
                .setUri("{CCE6A557-97BC-4b89-ADB6-D9C93CAAB3DF}");
        grid = spy(XlsSheetGridModel.of(sheet));
        edited = new GridTable(1, 2, 3, 3, grid);
        var otherTables = new OtherTables(edited);

        otherTables.holdRowsBelow(2);
        new UndoableInsertRowsAction(1, edited.getHeight(), EmptyMetaInfoWriter.getInstance(), otherTables)
                .doAction(edited);

        verify(grid, times(1)).moveRows(anyInt(), anyInt());
        assertEquals("Datatype Below", value(6, 2));
    }

    @Test
    void keepsAnEmptyRowAboveATableStartingRightUnderTheCornerOfTheEditedOne() {
        write(4, 1, "Datatype Corner");
        write(5, 1, "String");

        insertRowsAtTheEnd(1);

        assertEquals("C2:D5", a1(edited.getRegion()));
        // one row added, one empty row kept between the tables
        assertEquals("Datatype Corner", value(6, 1));
    }

    @Test
    void movesNothingWhenTheRowsAddedLeaveAnEmptyRowAboveTheNextTable() {
        sheet.shiftRows(6, 7, 3);
        grid = XlsSheetGridModel.of(sheet);
        edited = new GridTable(1, 2, 3, 3, grid);

        insertRowsAtTheEnd(1);

        assertEquals("C2:D5", a1(edited.getRegion()));
        assertEquals("Datatype Below", value(9, 2));
    }

    @Test
    void movesTheTableUnderTheLowestOneWhenATableBesideRunsPastItsBottom() {
        write(2, 6, "Datatype Beside");
        write(3, 6, "String", "id");
        write(4, 6, "String", "kind");

        insertRowsAtTheEnd(2);

        // Moving the rows would cut G3:H5 in two: the table goes under the lowest table, C7:D8, in its column
        assertEquals("C10:D14", a1(edited.getRegion()));
        assertEquals("Datatype Edited", value(9, 2));
        assertEquals("Datatype Below", value(6, 2));
        assertEquals("Datatype Beside", value(2, 6));
    }

    @Test
    void makesRoomForAPropertyRowByMovingTheRowsBelow() {
        // the table below stands one empty row under the edited one
        sheet.shiftRows(6, 7, -1);
        grid = XlsSheetGridModel.of(sheet);
        edited = new GridTable(1, 2, 3, 3, grid);

        UndoableInsertRowsAction.makeRoom(edited, 1, 0, new OtherTables(edited), EmptyMetaInfoWriter.getInstance());

        assertEquals("C2:D4", a1(edited.getRegion()));
        assertEquals("Datatype Below", value(6, 2));
    }

    @Test
    void movesATableWithNoRoomForItsPropertyColumns() {
        write(1, 5, "Datatype Right");
        write(2, 5, "String", "id");

        UndoableInsertRowsAction.makeRoom(edited, 1, 1, new OtherTables(edited), EmptyMetaInfoWriter.getInstance());

        assertEquals("C10:D12", a1(edited.getRegion()));
        assertEquals("Datatype Below", value(6, 2));
    }

    private void insertRowsAtTheEnd(int nRows) {
        new UndoableInsertRowsAction(nRows,
                edited.getHeight(),
                EmptyMetaInfoWriter.getInstance(),
                new OtherTables(edited)).doAction(edited);
    }

    private String value(int row, int column) {
        return sheet.getRow(row).getCell(column).getStringCellValue();
    }

    private void write(int row, int column, String... values) {
        var sheetRow = sheet.getRow(row) == null ? sheet.createRow(row) : sheet.getRow(row);
        for (var i = 0; i < values.length; i++) {
            sheetRow.createCell(column + i).setCellValue(values[i]);
        }
    }

    private static String a1(IGridRegion region) {
        return XlsUtil.xlsCellPresentation(region.getLeft(), region.getTop()) + ":"
                + XlsUtil.xlsCellPresentation(region.getRight(), region.getBottom());
    }
}
