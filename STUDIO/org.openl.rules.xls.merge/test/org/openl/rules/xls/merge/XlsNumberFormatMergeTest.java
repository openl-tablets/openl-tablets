package org.openl.rules.xls.merge;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import static org.openl.rules.xls.merge.MergeFixture.OTHER;
import static org.openl.rules.xls.merge.MergeFixture.RULES;
import static org.openl.rules.xls.merge.MergeFixture.cell;
import static org.openl.rules.xls.merge.MergeFixture.cellOf;
import static org.openl.rules.xls.merge.MergeFixture.other;
import static org.openl.rules.xls.merge.MergeFixture.set;

import java.io.IOException;
import java.util.Set;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import org.openl.rules.xls.merge.diff.DiffStatus;

/**
 * Merges revisions that number their custom number formats differently.
 */
class XlsNumberFormatMergeTest {

    private static final String DATE = "[$-409]dd\\-mmm\\-yy";

    /** BASE and OUR revision: the only custom format, 164, is a date. */
    private static final MergeFixture FIXTURE = new MergeFixture(workbook -> {
        MergeFixture.tables(workbook);
        var date = style(workbook, BorderStyle.NONE);
        date.setDataFormat(workbook.createDataFormat().getFormat(DATE));
        var cell = cellOf(workbook.createSheet(OTHER), 0, 0);
        cell.setCellValue(45000);
        cell.setCellStyle(date);
    });

    /** Only THEIR revision changes the sheet, so the merge copies the whole sheet. */
    @Test
    void sheetTakenFromTheirs_keepsNumberFormats() throws IOException {
        var merged = FIXTURE.mergeXlsx(sheet -> set(other(sheet), 1, 0, "ours"),
                XlsNumberFormatMergeTest::renumberFormats);

        assertTheirFormats(merged);
    }

    /** Both revisions change the sheet, so the merge takes only the table that THEIR revision changed. */
    @Test
    void tableTakenFromTheirs_keepsNumberFormats() throws IOException {
        var merged = FIXTURE.mergeXlsx(sheet -> set(sheet, 2, 5, "ours"), XlsNumberFormatMergeTest::renumberFormats);

        assertTheirFormats(merged);
    }

    /** A style of OUR workbook that differs in nothing but what its format id means is not the style of THEIR cell. */
    @Test
    void sameIdOfAnotherFormat_isAnotherStyle() throws IOException {
        var fixture = new MergeFixture(workbook -> {
            MergeFixture.tables(workbook);
            format(workbook.createSheet(OTHER), 0, 0, DATE);
        });

        var merged = fixture.mergeXlsx(sheet -> set(sheet, 2, 5, "ours"), XlsNumberFormatMergeTest::renumberFormats);

        assertTheirFormats(merged);
    }

    /** THEIR revision changes nothing but the format of a cell, and the new format has the id of the old one. */
    @Test
    void formatChangedUnderTheSameId_isMerged() throws IOException {
        var fixture = new MergeFixture(workbook -> {
            MergeFixture.tables(workbook);
            format(workbook.getSheet(RULES), 3, 1, DATE);
        });

        var merged = fixture.mergeXlsx(sheet -> set(sheet, 2, 5, "ours"),
                sheet -> ((XSSFWorkbook) sheet.getWorkbook()).createDataFormat().putFormat((short) 164, "0.000"));

        assertEquals("0.000", format(merged, 3, 1));
    }

    @Test
    void xlsSheetTakenFromTheirs_keepsNumberFormats() throws IOException {
        var fixture = new MergeFixture(MergeFixture::tables);

        var merged = fixture.merge(HSSFWorkbook::new, sheet -> format(sheet, 5, 5, DATE), sheet -> {
            format(sheet, 10, 1, "0.0000");
            format(sheet, 11, 1, "0.00000");
        });

        assertAll(() -> assertEquals("0.0000", format(merged, 10, 1)),
                () -> assertEquals("0.00000", format(merged, 11, 1)));
    }

    /** A format THEIR workbook names and does not define is the general one, and spoils no other format. */
    @Test
    void undefinedFormat_isGeneral() throws IOException {
        var merged = FIXTURE.mergeXlsx(sheet -> set(sheet, 2, 5, "ours"), sheet -> {
            put(sheet, 10, 1, 1, (short) 170);
            format(sheet, 11, 1, "0.000");
        });

        assertAll(() -> assertEquals("General", format(merged, 10, 1)),
                () -> assertEquals("0.000", format(merged, 11, 1)),
                () -> assertEquals(DATE, format(other(merged), 0, 0)));
    }

    /** Excel writes no code for the formats of the East Asian settings, such as the date 58. */
    @Test
    void builtInFormatWithNoCode_isKept() throws IOException {
        var merged = FIXTURE.mergeXlsx(sheet -> set(sheet, 2, 5, "ours"),
                sheet -> put(sheet, 10, 1, 45000, (short) 58));

        assertAll(() -> assertEquals(58, cell(merged, 10, 1).getCellStyle().getDataFormat()),
                () -> assertEquals(DATE, format(other(merged), 0, 0)));
    }

    /** Excel saves the code of a built-in format by the regional settings, which is no change of the sheet. */
    @Test
    void builtInFormatSavedWithOtherRegionalSettings_isNoChange() throws IOException {
        var fixture = new MergeFixture(workbook -> {
            MergeFixture.tables(workbook);
            workbook.createSheet(OTHER);
            put(workbook.getSheet(RULES), 3, 1, 5, (short) 43);
        });

        var diff = fixture.diff(XSSFWorkbook::new, sheet -> {
        }, sheet -> {
            ((XSSFWorkbook) sheet.getWorkbook()).createDataFormat().putFormat((short) 43, "_-* #,##0.00_-");
            set(other(sheet), 0, 0, "theirs");
        });

        assertEquals(Set.of(OTHER), Set.copyOf(diff.getSheetDiffResult().getDiffSheets(DiffStatus.THEIR)));
    }

    @Test
    void xlsBuiltInFormats_areKept() throws IOException {
        var merged = new MergeFixture(MergeFixture::tables).merge(HSSFWorkbook::new,
                sheet -> set(sheet, 2, 5, "ours"),
                sheet -> {
                    put(sheet, 10, 1, 45000, (short) 14);
                    put(sheet, 11, 1, 45000, (short) 27);
                });

        assertAll(() -> assertEquals(14, cell(merged, 10, 1).getCellStyle().getDataFormat()),
                () -> assertEquals(27, cell(merged, 11, 1).getCellStyle().getDataFormat()));
    }

    /**
     * Numbers the custom formats as a tool that saved the workbook again does, and changes the numbers of the data
     * table.
     */
    private static void renumberFormats(Sheet sheet) {
        var workbook = (XSSFWorkbook) sheet.getWorkbook();
        var formats = workbook.createDataFormat();
        formats.putFormat((short) 164, "General");
        formats.putFormat((short) 165, "0%");
        formats.putFormat((short) 166, "@");
        formats.putFormat((short) 167, DATE);
        cell(other(sheet), 0, 0).getCellStyle().setDataFormat((short) 167);
        put(sheet, 10, 1, 1, (short) 164);
        put(sheet, 11, 1, 0.5, (short) 165);
        put(sheet, 11, 2, 7, (short) 166);
        put(sheet, 10, 2, 45000, (short) 167);
    }

    private static void put(Sheet sheet, int row, int column, double value, short format) {
        var style = style(sheet.getWorkbook(), BorderStyle.THIN);
        style.setDataFormat(format);
        var cell = cellOf(sheet, row, column);
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    private static CellStyle style(Workbook workbook, BorderStyle border) {
        var style = workbook.createCellStyle();
        style.setBorderTop(border);
        return style;
    }

    private static void format(Sheet sheet, int row, int column, String format) {
        var style = style(sheet.getWorkbook(), BorderStyle.THIN);
        style.setDataFormat(sheet.getWorkbook().createDataFormat().getFormat(format));
        cellOf(sheet, row, column).setCellStyle(style);
    }

    private static void assertTheirFormats(Sheet merged) {
        assertAll(() -> assertEquals("General", format(merged, 10, 1)),
                () -> assertFalse(DateUtil.isCellDateFormatted(cell(merged, 10, 1)), "a number is read as a date"),
                () -> assertEquals("0%", format(merged, 11, 1)),
                () -> assertEquals("@", format(merged, 11, 2)),
                () -> assertEquals(DATE, format(merged, 10, 2)),
                () -> assertEquals(DATE, format(other(merged), 0, 0)));
    }

    private static String format(Sheet sheet, int row, int column) {
        return cell(sheet, row, column).getCellStyle().getDataFormatString();
    }
}
