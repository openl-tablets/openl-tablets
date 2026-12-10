package org.openl.excel.parser.sax;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.excel.parser.BaseReaderTest;
import org.openl.excel.parser.ExcelReader;
import org.openl.excel.parser.FolderUtils;

class SAXReaderFromFileTest extends BaseReaderTest {
    @Override
    protected ExcelReader createReader() {
        return new SAXReader(FolderUtils.getResourcesFolder() + "small.xlsx");
    }

    @Test
    void getSheetRelationIds() {
        var sheets = reader.getSheets().stream().map(SAXSheetDescriptor.class::cast).toList();

        assertEquals(4, sheets.size());

        assertNotNull(sheets.getFirst().getRelationId());
        assertNotNull(sheets.get(1).getRelationId());
        assertNotNull(sheets.get(2).getRelationId());
    }

    @Test
    void everySheetReadsItsTextFromTheSharedStringsOfTheWorkbook(@TempDir Path dir) throws IOException {
        var file = dir.resolve("shared.xlsx");
        try (var workbook = new XSSFWorkbook(); var out = Files.newOutputStream(file)) {
            for (var name : List.of("First", "Second", "Third")) {
                var row = workbook.createSheet(name).createRow(0);
                row.createCell(0).setCellValue("shared");
                row.createCell(1).setCellValue(name + " only");
            }
            workbook.write(out);
        }

        try (var sax = new SAXReader(file.toString())) {
            var sheets = sax.getSheets();
            for (var i = 0; i < sheets.size(); i++) {
                assertArrayEquals(new Object[]{"shared", sheets.get(i).getName() + " only"},
                        sax.getCells(sheets.get(i))[0]);
            }
            assertArrayEquals(new Object[]{"shared", "First only"},
                    sax.getCells(sheets.getFirst())[0],
                    "A sheet read again reads the same text");
        }
    }

}
