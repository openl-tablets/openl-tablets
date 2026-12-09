package org.openl.excel.parser.event;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.poi.hssf.usermodel.HSSFFormulaEvaluator;
import org.apache.poi.hssf.usermodel.HSSFRow;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.excel.parser.AlignedValue;

class EventReaderFormulaIndentTest {

    @Test
    void numericFormulaTakesItsOwnIndent(@TempDir Path dir) throws IOException {
        var file = dir.resolve("formulas.xls");
        try (var workbook = new HSSFWorkbook()) {
            var indented = workbook.createCellStyle();
            indented.setIndention((short) 2);
            var sheet = workbook.createSheet("Main");

            // An indented text followed by a formula without an indent
            HSSFRow row = sheet.createRow(0);
            row.createCell(0).setCellValue("x");
            row.getCell(0).setCellStyle(indented);
            row.createCell(1).setCellFormula("1+1");

            // A text without an indent followed by an indented formula
            row = sheet.createRow(1);
            row.createCell(0).setCellValue("y");
            row.createCell(1).setCellFormula("2+2");
            row.getCell(1).setCellStyle(indented);

            HSSFFormulaEvaluator.evaluateAllFormulaCells(workbook);
            try (var out = Files.newOutputStream(file)) {
                workbook.write(out);
            }
        }

        try (var reader = new EventReader(file.toString())) {
            var cells = reader.getCells(reader.getSheets().getFirst());
            assertEquals(new AlignedValue("x", (short) 2), cells[0][0]);
            assertEquals(2, cells[0][1]);
            assertEquals("y", cells[1][0]);
            assertEquals(new AlignedValue(4, (short) 2), cells[1][1]);
        }
    }
}
