package org.openl.rules.dt.validator;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.message.OpenLMessage;
import org.openl.rules.runtime.RulesEngineFactory;

/**
 * The text of the check of uncovered and overlapped cases.
 *
 * @author Yury Molchan
 */
class DecisionTableValidationResultTest {

    @Test
    void showsThreeBlockingRulesAndCountsTheRest(@TempDir Path dir) throws Exception {
        var workbook = dir.resolve("Rules.xlsx");
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Rules");
            row(sheet, 0, "SimpleRules String pick(String a)");
            row(sheet, 1, "properties", "validateDT", "on");
            row(sheet, 2, "A", "Result");
            for (var i = 1; i <= 4; i++) {
                row(sheet, 2 + i, "x", "r" + i);
            }
            try (OutputStream out = Files.newOutputStream(workbook)) {
                book.write(out);
            }
        }
        var messages = new RulesEngineFactory<>(workbook.toString()).getCompiledOpenClass().getAllMessages();

        assertEquals("""
                Rule #0 completely blocks rule #1. For example: a = x\r
                Rule #1 completely blocks rule #2. For example: a = x\r
                Rule #2 completely blocks rule #3. For example: a = x\r
                  3 more ...""", messages.stream().map(OpenLMessage::getSummary).findFirst().orElseThrow());
    }

    private static void row(Sheet sheet, int index, String... values) {
        var row = sheet.createRow(index);
        for (var i = 0; i < values.length; i++) {
            row.createCell(i).setCellValue(values[i]);
        }
    }
}
