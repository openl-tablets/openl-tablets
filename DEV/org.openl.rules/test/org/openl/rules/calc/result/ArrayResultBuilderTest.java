package org.openl.rules.calc.result;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.TestUtils;
import org.openl.rules.runtime.RulesEngineFactory;

class ArrayResultBuilderTest {

    @TempDir
    Path folder;

    @Test
    void anEmptyReturnCellOfAPrimitiveArrayIsZero() throws IOException {
        var file = folder.resolve("Returns.xlsx");
        try (var workbook = new XSSFWorkbook(); var output = Files.newOutputStream(file)) {
            var sheet = workbook.createSheet("Main");
            sheet.createRow(0).createCell(0).setCellValue("Spreadsheet double[] calc()");
            var header = sheet.createRow(1);
            header.createCell(0).setCellValue("Step");
            header.createCell(1).setCellValue("A");
            header.createCell(2).setCellValue("B");
            var row = sheet.createRow(2);
            row.createCell(0).setCellValue("RETURN");
            row.createCell(1).setCellValue("= (Double) null");
            row.createCell(2).setCellValue("= (Double) 2.5");
            workbook.write(output);
        }

        var factory = new RulesEngineFactory<>(file.toString());
        var compiled = factory.getCompiledOpenClass();
        assertFalse(compiled.hasErrors(), () -> compiled.getAllMessages().toString());

        double[] result = TestUtils.invoke(factory.newEngineInstance(), "calc");

        assertArrayEquals(new double[] {0.0, 2.5}, result);
    }
}
