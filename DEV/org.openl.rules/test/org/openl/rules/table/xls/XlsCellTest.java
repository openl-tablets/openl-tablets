package org.openl.rules.table.xls;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.Calendar;

import org.apache.poi.ss.usermodel.FormulaError;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.rules.lang.xls.XlsSheetSourceCodeModule;
import org.openl.rules.lang.xls.XlsWorkbookSourceCodeModule;
import org.openl.rules.lang.xls.load.SimpleWorkbookLoader;
import org.openl.rules.table.IGrid;
import org.openl.source.impl.URLSourceCodeModule;

class XlsCellTest {

    private static XlsSheetGridModel xsGrid;

    @BeforeEach
    void before() {
        var source = new URLSourceCodeModule("./test/rules/XlsCellTest.xls");
        var wbSrc = new XlsWorkbookSourceCodeModule(source);

        var sheetSrc = new XlsSheetSourceCodeModule(0, wbSrc);

        xsGrid = new XlsSheetGridModel(sheetSrc);
    }

    @Test
    void testStringDateMergedCell() {
        var cell = xsGrid.getCell(2, 15);
        var nativeDate = cell.getNativeDate();
        Calendar instance = Calendar.getInstance();
        instance.set(Calendar.YEAR, 2010);
        instance.set(Calendar.MONTH, 0);
        instance.set(Calendar.DAY_OF_MONTH, 1);
        instance.set(Calendar.HOUR_OF_DAY, 0);
        instance.set(Calendar.MINUTE, 0);
        instance.set(Calendar.SECOND, 0);
        instance.set(Calendar.MILLISECOND, 0);
        assertEquals(instance.getTime(), nativeDate);
    }

    @Test
    void testStringMergedCell() {
        var cell = xsGrid.getCell(1, 3);
        assertEquals(1, cell.getAbsoluteColumn());
        assertEquals(1, cell.getColumn());
        assertEquals(3, cell.getAbsoluteRow());
        assertEquals(3, cell.getRow());

        // test region methods.
        var gridRegion = cell.getAbsoluteRegion();
        assertEquals(3, gridRegion.getTop());
        assertEquals(4, gridRegion.getBottom());

        assertEquals(1, gridRegion.getLeft());
        assertEquals(2, gridRegion.getRight());

        gridRegion = cell.getRegion();
        assertEquals(3, gridRegion.getTop());
        assertEquals(4, gridRegion.getBottom());

        assertEquals(1, gridRegion.getLeft());
        assertEquals(2, gridRegion.getRight());

        assertEquals(2, cell.getWidth());
        assertEquals(2, cell.getHeight());
    }

    @Test
    void testStringMergedCellData() {
        var cell = xsGrid.getCell(1, 3);
        // test data.
        assertNull(cell.getFormula());

        assertTrue(cell.getNativeBoolean());

        assertTrue(cell.hasNativeType());
        assertEquals(IGrid.CELL_TYPE_STRING, cell.getNativeType());
        assertEquals(IGrid.CELL_TYPE_STRING, cell.getType());

        assertEquals("hello everybody!", cell.getStringValue());

        var e = assertThrows(IllegalStateException.class, cell::getNativeDate);
        // can`t get numeric values from string cell
        assertEquals("Cannot get a NUMERIC value from a STRING cell", e.getMessage());
        e = assertThrows(IllegalStateException.class, cell::getNativeNumber);
        // can`t get numeric values from string cell
        assertEquals("Cannot get a NUMERIC value from a STRING cell", e.getMessage());

        var font = cell.getFont();
        assertEquals("Arial", font.getName());

        var objectValue = cell.getObjectValue();
        assertTrue(objectValue instanceof String);
        assertEquals("hello everybody!", objectValue.toString());
    }

    @Test
    void testDoubleMergedCell() {
        var cell = xsGrid.getCell(5, 8);
        assertEquals(5, cell.getAbsoluteColumn());
        assertEquals(5, cell.getColumn());
        assertEquals(8, cell.getAbsoluteRow());
        assertEquals(8, cell.getRow());

        // test region methods.
        var gridRegion = cell.getAbsoluteRegion();
        assertEquals(7, gridRegion.getTop());
        assertEquals(9, gridRegion.getBottom());

        assertEquals(4, gridRegion.getLeft());
        assertEquals(7, gridRegion.getRight());

        gridRegion = cell.getRegion();
        assertEquals(7, gridRegion.getTop());
        assertEquals(9, gridRegion.getBottom());

        assertEquals(4, gridRegion.getLeft());
        assertEquals(7, gridRegion.getRight());

        assertEquals(1, cell.getWidth());
        assertEquals(1, cell.getHeight());

        // test data.
        assertNull(cell.getFormula());

        assertTrue(cell.getNativeBoolean());

        assertTrue(cell.hasNativeType());
        assertEquals(IGrid.CELL_TYPE_BLANK, cell.getNativeType());
        assertEquals(IGrid.CELL_TYPE_NUMERIC, cell.getType());

        assertEquals("123.343", cell.getStringValue());

        var dateValue = cell.getNativeDate();
        assertNull(dateValue);

        var doubleVaue = cell.getNativeNumber();
        assertEquals(0.0, doubleVaue, 0.001); // the native value of this cell in excel is 0.

        var font = cell.getFont();
        assertEquals("Arial", font.getName());

        var objectValue = cell.getObjectValue();
        assertTrue(objectValue instanceof Double);
        assertEquals(123.343, (Double) objectValue, 0.001); // the value will be taken from the top left
        // cell from the region
    }

    /**
     * A merge may start at a cell the sheet holds nothing for: its cells have no formula and are blank, and the version
     * of a table over them is computed.
     */
    @Test
    void aMergeOverNoCellHasNoFormula() throws IOException {
        try (var workbook = new XSSFWorkbook()) {
            workbook.createSheet().addMergedRegion(CellRangeAddress.valueOf("A1:B2"));
            var source = new XlsWorkbookSourceCodeModule(new URLSourceCodeModule("./test/rules/XlsCellTest.xls"),
                    new SimpleWorkbookLoader(workbook));
            var grid = new XlsSheetGridModel(new XlsSheetSourceCodeModule(0, source));

            assertNull(grid.getCell(0, 0).getFormula());
            assertNull(grid.getCell(1, 1).getFormula());
            assertEquals(IGrid.CELL_TYPE_BLANK, grid.getCell(1, 1).getType());
        }
    }

    @Test
    void aFormulaAndAnErrorKeepTheirTypes() throws IOException {
        try (var workbook = new XSSFWorkbook()) {
            var row = workbook.createSheet().createRow(0);
            row.createCell(0).setCellFormula("1+1");
            row.createCell(1).setCellErrorValue(FormulaError.DIV0);
            var source = new XlsWorkbookSourceCodeModule(new URLSourceCodeModule("./test/rules/XlsCellTest.xls"),
                    new SimpleWorkbookLoader(workbook));
            var grid = new XlsSheetGridModel(new XlsSheetSourceCodeModule(0, source));

            assertEquals(IGrid.CELL_TYPE_FORMULA, grid.getCell(0, 0).getType());
            assertEquals(IGrid.CELL_TYPE_ERROR, grid.getCell(1, 0).getType());
        }
    }

    @Test
    void aCellMergedWithNoneIsTheTopLeftCellOfItsRegion() {
        // B4:C5 is merged.
        var covered = xsGrid.getCell(2, 4).getTopLeftCellFromRegion();
        assertEquals(1, covered.getAbsoluteColumn(), "A cell a merge covers");
        assertEquals(3, covered.getAbsoluteRow(), "A cell a merge covers");

        var alone = xsGrid.getCell(0, 0);
        assertSame(alone, alone.getTopLeftCellFromRegion(), "A cell merged with none");
    }
}
