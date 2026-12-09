package org.openl.rules.testmethod;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.message.OpenLMessage;
import org.openl.message.Severity;
import org.openl.rules.runtime.RulesEngineFactory;

/**
 * A test case declaring both an expected result and an expected error is reported at the cell of its expected error.
 *
 * @author Yury Molchan
 */
class AmbiguousExpectationTest {

    @TempDir
    Path tempDir;

    @Test
    void pointsAtExpectedErrorCellOfTitledColumn() throws IOException {
        var path = tempDir.resolve("ambiguous.xlsx");
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("Tests");
            writeRow(sheet, 0, "SimpleRules String hello(Integer x)");
            writeRow(sheet, 1, "x", "Result");
            writeRow(sheet, 2, "1", "Good Morning");
            writeRow(sheet, 4, "Test hello helloTest");
            writeRow(sheet, 5, "x", "_res_", "_error_");
            writeRow(sheet, 6, "X", "Result", "Expected Error");
            writeRow(sheet, 7, "1", "Good Morning");
            writeRow(sheet, 8, "1", "Good Morning", "Wrong");
            try (var output = Files.newOutputStream(path)) {
                workbook.write(output);
            }
        }

        var compiled = new RulesEngineFactory<>(path.toString()).getCompiledOpenClass();

        var errors = compiled.getAllMessages()
                .stream()
                .filter(message -> message.getSeverity() == Severity.ERROR)
                .map(OpenLMessage::getSourceLocation)
                .toList();
        assertEquals(1, errors.size(), errors::toString);
        assertEquals("cell=C9", errors.getFirst().replaceAll(".*[?&](cell=[^&]*).*", "$1"));
    }

    private static void writeRow(org.apache.poi.ss.usermodel.Sheet sheet, int index, String... values) {
        var row = sheet.createRow(index);
        for (var i = 0; i < values.length; i++) {
            row.createCell(i).setCellValue(values[i]);
        }
    }
}
