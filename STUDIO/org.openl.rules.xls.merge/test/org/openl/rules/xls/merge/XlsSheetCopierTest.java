package org.openl.rules.xls.merge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class XlsSheetCopierTest {

    private static final Path FUNC_TEST = Path.of("test-resources/functional-copy");
    private static final Path TARGET = Path.of("target/test-merged");

    @BeforeAll
    static void setUp() {
        ZipSecureFile.setMinInflateRatio(0.001);
    }

    /** A copied number is stored as its source stores it: {@code 24}, not {@code 24.0}, and with no type. */
    @Test
    void copiesNumbersAsStored() throws IOException {
        try (var src = new XSSFWorkbook(); var dest = new XSSFWorkbook()) {
            var row = src.createSheet("Numbers").createRow(0);
            row.createCell(0).getCTCell().setV("24");
            row.createCell(1).getCTCell().setV("1.1000000000000001");
            var formula = row.createCell(2).getCTCell();
            formula.addNewF().setStringValue("A1+1");
            formula.setV("25");

            XlsSheetCopier.copy(src, src.getSheetAt(0), dest, dest.createSheet("Numbers"), null);

            var copied = dest.getSheetAt(0).getRow(0);
            for (var column = 0; column < 3; column++) {
                var ct = copied.getCell(column).getCTCell();
                assertEquals(row.getCell(column).getCTCell().getV(), ct.getV(), "value of column " + column);
                assertFalse(ct.isSetT(), "type of column " + column);
            }
            assertEquals("A1+1", copied.getCell(2).getCellFormula());
        }
    }

    /** A copied cell keeps a font that differs from the default one by its strikeout only. */
    @Test
    void copiesStrikeout() throws IOException {
        try (var src = new HSSFWorkbook(); var dest = new HSSFWorkbook()) {
            var font = src.createFont();
            font.setStrikeout(true);
            var cell = src.createSheet("Fonts").createRow(0).createCell(0);
            var style = src.createCellStyle();
            style.cloneStyleFrom(cell.getCellStyle());
            style.setFont(font);
            cell.setCellValue("x");
            cell.setCellStyle(style);

            XlsSheetCopier.copy(src, src.getSheetAt(0), dest, dest.createSheet("Fonts"), null);

            var copied = dest.getSheetAt(0).getRow(0).getCell(0);
            assertTrue(dest.getFontAt(copied.getCellStyle().getFontIndex()).getStrikeout());
        }
    }

    /** Cells of one style copied into another workbook share one style there, found or added once. */
    @Test
    void copiesCellsOfOneStyleWithOneStyle() throws IOException {
        try (var xlsx = new XSSFWorkbook(); var xls = new HSSFWorkbook()) {
            for (Workbook src : List.of(xlsx, xls)) {
                var bold = src.createFont();
                bold.setBold(true);
                var style = src.createCellStyle();
                style.setFont(bold);
                var sheet = src.createSheet("Styles");
                for (var i = 0; i < 3; i++) {
                    var cell = sheet.createRow(i).createCell(0);
                    cell.setCellValue(i);
                    cell.setCellStyle(style);
                }
                try (var dest = WorkbookFactory.create(src instanceof XSSFWorkbook)) {
                    var styles = dest.getNumCellStyles();
                    var target = dest.createSheet("Styles");

                    XlsSheetCopier.copy(src, sheet, dest, target, null);

                    var name = src.getClass().getSimpleName();
                    assertEquals(styles + 1, dest.getNumCellStyles(), name);
                    var copied = target.getRow(0).getCell(0).getCellStyle();
                    assertTrue(dest.getFontAt(copied.getFontIndex()).getBold(), name);
                    for (var i = 1; i < 3; i++) {
                        assertEquals(copied.getIndex(), target.getRow(i).getCell(0).getCellStyle().getIndex(), name);
                    }
                }
            }
        }
    }

    /** The merged regions of a sheet are replaced whole, and regions that overlap are refused. */
    @Test
    void replacesMergedRegions() throws IOException {
        try (var xlsx = new XSSFWorkbook(); var xls = new HSSFWorkbook()) {
            for (Workbook workbook : List.of(xlsx, xls)) {
                var sheet = workbook.createSheet("Merges");
                sheet.addMergedRegion(CellRangeAddress.valueOf("A1:B1"));
                sheet.addMergedRegion(CellRangeAddress.valueOf("A3:A4"));
                var regions = List.of(CellRangeAddress.valueOf("C1:D2"), CellRangeAddress.valueOf("A5:B5"));

                XlsSheetCopier.replaceMergedRegions(regions, sheet);

                var name = workbook.getClass().getSimpleName();
                assertEquals(regions, sheet.getMergedRegions(), name);
                var overlapping = List.of(CellRangeAddress.valueOf("A1:B2"), CellRangeAddress.valueOf("B2:C3"));
                assertThrows(IllegalStateException.class,
                        () -> XlsSheetCopier.replaceMergedRegions(overlapping, sheet),
                        name);
            }
        }
    }

    /** A copied row keeps the height a user set for it, and a row fitted to its content stays fitted. */
    @Test
    void copiesOnlyTheHeightsUsersSet() throws IOException {
        try (var xlsx = new XSSFWorkbook(); var xls = new HSSFWorkbook()) {
            for (Workbook src : List.of(xlsx, xls)) {
                var sheet = src.createSheet("Rows");
                sheet.createRow(0).createCell(0).setCellValue("fitted");
                var custom = sheet.createRow(1);
                custom.createCell(0).setCellValue("custom");
                custom.setHeight((short) 600);
                var dest = WorkbookFactory.create(src instanceof XSSFWorkbook).createSheet("Rows");

                XlsSheetCopier.copy(src, sheet, dest.getWorkbook(), dest, null);

                assertEquals(-1, XlsSheetMerger.customHeight(dest.getRow(0)), src.getClass().getSimpleName());
                assertEquals(600, XlsSheetMerger.customHeight(dest.getRow(1)), src.getClass().getSimpleName());
                dest.getWorkbook().close();
            }
        }
    }

    /** A sheet copied keeps all of its pictures, those that share a name included. */
    @Test
    void copiesPicturesThatShareAName() throws IOException {
        try (var src = new XSSFWorkbook(); var dest = savedWithPictures()) {
            var sheet = XlsSheetsMatcherTest.sheetWithPictures(src, 1, 5);
            var target = dest.getSheetAt(0);

            XlsSheetCopier.copy(src, sheet, dest, target, null);

            assertEquals(2, new Cursor(dest, target).getSheetPictures().size());
            assertFalse(XlsSheetsMatcher.hasChanges(src, sheet, dest, target));
        }
    }

    /** A workbook read from a file, as a merge reads it, with a sheet holding one picture. */
    private static XSSFWorkbook savedWithPictures() throws IOException {
        try (var workbook = new XSSFWorkbook(); var bytes = new ByteArrayOutputStream()) {
            XlsSheetsMatcherTest.sheetWithPictures(workbook, 3);
            workbook.write(bytes);
            return new XSSFWorkbook(new ByteArrayInputStream(bytes.toByteArray()));
        }
    }

    @Test
    void testFunctional() throws IOException {
        var files = FUNC_TEST.toFile().listFiles();
        assertNotNull(files);
        var counter = 0;
        var success = true;
        for (File file : files) {
            var name = file.getName();
            if (file.isDirectory() || !name.endsWith(".xlsx") && !name.endsWith(".xls")) {
                continue;
            }
            var destCopyFile = TARGET.resolve(FUNC_TEST.relativize(Path.of(file.getPath())));
            if (Files.exists(destCopyFile)) {
                Files.delete(destCopyFile);
            } else {
                Files.createDirectories(destCopyFile.getParent());
            }
            // the sheets are copied into the same workbook with no sheets, as a merge copies a sheet of a revision
            // into another revision, which has the same styles and theme
            try (Workbook srcWorkbook = WorkbookFactory.create(file, null, true);
                 var in = Files.newInputStream(file.toPath());
                 Workbook destWorkbook = WorkbookFactory.create(in)) {
                while (destWorkbook.getNumberOfSheets() > 0) {
                    destWorkbook.removeSheetAt(0);
                }
                for (var srcSheet : srcWorkbook) {
                    var destSheet = destWorkbook.createSheet(srcSheet.getSheetName());
                    XlsSheetCopier.copy(srcWorkbook, srcSheet, destWorkbook, destSheet, null);
                }
                try (OutputStream out = Files.newOutputStream(destCopyFile)) {
                    destWorkbook.write(out);
                }
            }
            if (!XlsSheetsMatcherTest.matchWorkbooksTest(file.toPath(), destCopyFile)) {
                success = false;
            }
            counter++;
        }
        assertTrue(counter > 0);
        assertTrue(success);
    }

}
