package org.openl.rules.xls.merge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.helpers.MessageFormatter;

class XlsSheetsMatcherTest {

    private static final Path TEST_RES = Path.of("test-resources");
    private static final Path TEST_CL = Path.of("target/test-classes");
    private static final Logger LOG = LoggerFactory.getLogger("Excel Sheet Matcher Test");

    @BeforeAll
    static void setUp() {
        ZipSecureFile.setMinInflateRatio(0.001);
    }

    @Test
    void testBaseWorkbook_shouldAlwaysMatchItself() throws IOException {
        assertTrue(matchWorkbooksTest(TEST_RES.resolve("BaseWorkbook.xlsx"), TEST_CL.resolve("BaseWorkbook.xlsx")));
    }

    static boolean matchWorkbooksTest(Path pathToWorkbook1, Path pathToWorkbook2) throws IOException {
        var failed = false;
        try (Workbook workbook1 = WorkbookFactory.create(pathToWorkbook1.toFile(), null, true);
             Workbook workbook2 = WorkbookFactory.create(pathToWorkbook2.toFile(), null, true)) {
            LOG.info("Testing \u001B[2;36m{}\u001B[0m and \u001B[2;36m{}\u001B[0m", pathToWorkbook1, pathToWorkbook2);
            Iterator<Sheet> sheetIt1 = workbook1.sheetIterator();
            while (sheetIt1.hasNext()) {
                var sheet1 = sheetIt1.next();
                var sheet2 = workbook2.getSheet(sheet1.getSheetName());
                if (sheet2 == null) {
                    failed = true;
                    error(sheet1.getSheetName(), "Cannot find {} in {}", sheet1.getSheetName(), pathToWorkbook2);
                } else if (XlsSheetsMatcher.hasChanges(workbook1, sheet1, workbook2, sheet2)) {
                    failed = true;
                    error(sheet1.getSheetName(), "Sheets are not the same");
                } else {
                    ok(sheet1.getSheetName());
                }
            }
        }

        return !failed;
    }

    /** A row of blank cells of the default style has no content, unless a merged region covers one of them. */
    @Test
    void aRowHasContentWhenAMergedRegionCoversABlankCell() throws IOException {
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet();
            sheet.createRow(0).createCell(0).setBlank();
            sheet.createRow(1).createCell(1).setBlank();
            sheet.createRow(2).createCell(0).setCellValue("x");
            sheet.addMergedRegion(new CellRangeAddress(1, 1, 1, 2));
            var cursor = new Cursor(workbook, sheet);

            assertTrue(rowHasNoContent(cursor, 0));
            assertFalse(rowHasNoContent(cursor, 1));
            assertFalse(rowHasNoContent(cursor, 2));
            assertTrue(rowHasNoContent(cursor, 3));
        }
    }

    /** Two styles are compared once for all the cells of the same two styles. */
    @Test
    void comparesTwoStylesOnce() throws IOException {
        try (var workbook = new XSSFWorkbook(); var other = new XSSFWorkbook()) {
            var cursor = new Cursor(workbook, workbook.createSheet());
            var otherCursor = new Cursor(other, other.createSheet());
            cursor.cellStyle = workbook.getCellStyleAt(0);
            otherCursor.cellStyle = other.getCellStyleAt(0);
            var comparisons = new AtomicInteger();

            assertTrue(cursor.equalStyles(otherCursor, () -> comparisons.incrementAndGet() > 0));
            assertTrue(cursor.equalStyles(otherCursor, () -> comparisons.incrementAndGet() > 0));
            otherCursor.cellStyle = other.createCellStyle();
            assertFalse(cursor.equalStyles(otherCursor, () -> comparisons.incrementAndGet() < 0));

            assertEquals(2, comparisons.get());
        }
    }

    private static boolean rowHasNoContent(Cursor cursor, int row) {
        cursor.row = cursor.sheet.getRow(row);
        return XlsSheetsMatcher.hasNoRowContent(cursor);
    }

    @Test
    void testBaseWorkbookAndChanged_shouldAlwaysChanged() throws IOException {
        assertTrue(notMatchWorkbooksTest(TEST_RES.resolve("BaseWorkbook.xlsx"), TEST_RES.resolve("Changed Workbook.xlsx")));
    }

    @Test
    void equalFormatting_comparesTheFontsOfCellsOfTwoWorkbooks() throws IOException {
        try (var workbook = new XSSFWorkbook(); var other = new XSSFWorkbook()) {
            var cell = workbook.createSheet().createRow(0).createCell(0);
            var otherCell = other.createSheet().createRow(0).createCell(0);
            assertTrue(XlsSheetsMatcher.equalFormatting(cell, otherCell));
            other.getFontAt(0).setFontName("Verdana");
            assertFalse(XlsSheetsMatcher.equalFormatting(cell, otherCell));
            // A missing cell has the default formatting.
            assertTrue(XlsSheetsMatcher.equalFormatting(null, null));
            assertTrue(XlsSheetsMatcher.equalFormatting(cell, null));
            var font = workbook.createFont();
            font.setBold(true);
            var bold = workbook.createCellStyle();
            bold.setFont(font);
            cell.setCellStyle(bold);
            assertFalse(XlsSheetsMatcher.equalFormatting(null, cell));
        }
    }

    /** Strikeout, a half-point size and superscript are changes of the font of a cell. */
    @Test
    void hasChanges_comparesStrikeoutSizeAndTypeOffsetOfTheFont() throws IOException {
        try (var workbook = new XSSFWorkbook()) {
            var plain = sheetWithFont(workbook, font -> {
            });
            assertFalse(XlsSheetsMatcher.hasChanges(workbook, plain, workbook, sheetWithFont(workbook, font -> {
            })));
            assertTrue(XlsSheetsMatcher.hasChanges(workbook,
                    plain,
                    workbook,
                    sheetWithFont(workbook, font -> font.setStrikeout(true))));
            assertTrue(XlsSheetsMatcher.hasChanges(workbook,
                    plain,
                    workbook,
                    sheetWithFont(workbook, font -> font.setFontHeight((short) (font.getFontHeight() + 10)))));
            assertTrue(XlsSheetsMatcher.hasChanges(workbook,
                    plain,
                    workbook,
                    sheetWithFont(workbook, font -> font.setTypeOffset(Font.SS_SUPER))));
        }
    }

    /** A fill colour written with no value, as some editors write it, is no colour: nothing is filled either way. */
    @Test
    void hasChanges_takesAnEmptyFillColourOfAnXlsxCellAsNoColour() throws IOException {
        try (var workbook = new XSSFWorkbook()) {
            var plain = sheetWithFill(workbook, style -> {
            });
            var empty = sheetWithFill(workbook, style -> {
                style.setFillForegroundColor(new XSSFColor());
                style.setFillBackgroundColor(new XSSFColor());
            });
            var red = sheetWithFill(workbook, style -> {
                style.setFillForegroundColor(new XSSFColor(new byte[] {(byte) 0xFF, 0, 0}));
                style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            });

            assertFalse(XlsSheetsMatcher.hasChanges(workbook, plain, workbook, empty));
            assertFalse(XlsSheetsMatcher.hasChanges(workbook, empty, workbook, plain));
            assertTrue(XlsSheetsMatcher.hasChanges(workbook, plain, workbook, red));
            assertTrue(XlsSheetsMatcher.hasChanges(workbook, empty, workbook, red));
        }
    }

    /** The fill colours of .xls cells are compared as before. */
    @Test
    void hasChanges_comparesTheFillColoursOfXlsCells() throws IOException {
        try (var workbook = new HSSFWorkbook()) {
            var plain = workbook.createSheet();
            plain.createRow(0).createCell(0).setCellValue("x");
            var same = workbook.createSheet();
            same.createRow(0).createCell(0).setCellValue("x");
            var red = workbook.createSheet();
            var cell = red.createRow(0).createCell(0);
            cell.setCellValue("x");
            var style = workbook.createCellStyle();
            style.setFillForegroundColor(IndexedColors.RED.getIndex());
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            cell.setCellStyle(style);

            assertFalse(XlsSheetsMatcher.hasChanges(workbook, plain, workbook, same));
            assertTrue(XlsSheetsMatcher.hasChanges(workbook, plain, workbook, red));
        }
    }

    private static Sheet sheetWithFill(XSSFWorkbook workbook, Consumer<XSSFCellStyle> change) {
        var style = workbook.createCellStyle();
        change.accept(style);
        var cell = workbook.createSheet().createRow(0).createCell(0);
        cell.setCellValue("x");
        cell.setCellStyle(style);
        return cell.getSheet();
    }

    /** A blank .xls cell with the default style is empty, as a blank .xlsx one is. */
    @Test
    void hasChanges_takesABlankXlsCellWithTheDefaultStyleAsEmpty() throws IOException {
        try (var workbook = new HSSFWorkbook()) {
            var sheet = workbook.createSheet();
            sheet.createRow(0).createCell(0).setCellValue("x");
            var other = workbook.createSheet();
            other.createRow(0).createCell(0).setCellValue("x");
            other.createRow(4).createCell(1);

            assertTrue(XlsSheetsMatcher.isUnstyled(other.getRow(4).getCell(1)));
            assertFalse(XlsSheetsMatcher.hasChanges(workbook, sheet, workbook, other));
        }
    }

    /** Pictures that share a name, as Apache POI names every picture it adds, are told apart by their order. */
    @Test
    void hasChanges_comparesPicturesThatShareAName() throws IOException {
        try (var workbook = new XSSFWorkbook()) {
            var sheet = sheetWithPictures(workbook, 1, 5);
            assertFalse(XlsSheetsMatcher.hasChanges(workbook, sheet, workbook, sheetWithPictures(workbook, 1, 5)));
            assertTrue(XlsSheetsMatcher.hasChanges(workbook, sheet, workbook, sheetWithPictures(workbook, 1)));
        }
    }

    /** A sheet with a picture at each row given, each named "Picture 1" by Apache POI. */
    static Sheet sheetWithPictures(Workbook workbook, int... rows) {
        var sheet = workbook.createSheet();
        var png = new byte[] { (byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10 };
        var picture = workbook.addPicture(png, Workbook.PICTURE_TYPE_PNG);
        var drawing = sheet.createDrawingPatriarch();
        for (int row : rows) {
            var anchor = workbook.getCreationHelper().createClientAnchor();
            anchor.setRow1(row);
            anchor.setRow2(row + 1);
            anchor.setCol1(1);
            anchor.setCol2(2);
            drawing.createPicture(anchor, picture);
        }
        return sheet;
    }

    private static Sheet sheetWithFont(Workbook workbook, Consumer<Font> change) {
        var font = workbook.createFont();
        change.accept(font);
        var style = workbook.createCellStyle();
        style.setFont(font);
        var cell = workbook.createSheet().createRow(0).createCell(0);
        cell.setCellValue("x");
        cell.setCellStyle(style);
        return cell.getSheet();
    }

    private boolean notMatchWorkbooksTest(Path pathToWorkbook1, Path pathToWorkbook2) throws IOException {
        var failed = false;
        try (Workbook workbook1 = WorkbookFactory.create(pathToWorkbook1.toFile(), null, true);
             Workbook workbook2 = WorkbookFactory.create(pathToWorkbook2.toFile(), null, true)) {
            LOG.info("Testing \u001B[2;36m{}\u001B[0m and \u001B[2;36m{}\u001B[0m", pathToWorkbook1, pathToWorkbook2);
            Iterator<Sheet> sheetIt1 = workbook1.sheetIterator();
            while (sheetIt1.hasNext()) {
                var sheet1 = sheetIt1.next();
                var sheet2 = workbook2.getSheet(sheet1.getSheetName());
                if (sheet2 == null) {
                    failed = true;
                    error(sheet1.getSheetName(), "Cannot find {} in {}", sheet1.getSheetName(), pathToWorkbook2);
                } else if (!XlsSheetsMatcher.hasChanges(workbook1, sheet1, workbook2, sheet2)) {
                    failed = true;
                    error(sheet1.getSheetName(), "Sheets are the same");
                } else {
                    ok(sheet1.getSheetName());
                }
            }
        }

        return !failed;
    }

    private static void ok(String sourceFile) {
        LOG.info("\u001B[1;32mSUCCESS\u001B[0m - in [\u001B[2;36m{}\u001B[0m] sheet", sourceFile);
    }

    private static void error(String sourceFile, String msg, Object... args) {
        LOG.error("\u001B[1;31mFAILURE\u001B[0m - in [\u001B[2;36m{}\u001B[0m] sheet\n        {}",
                sourceFile,
                MessageFormatter.arrayFormat(msg, args).getMessage());
    }

}
