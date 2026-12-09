package org.openl.rules.dt.algorithm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.rules.TestUtils;
import org.openl.rules.runtime.RulesEngineFactory;

/**
 * A condition that looks up the values of two columns in an array of inputs works when the other column has a
 * formula, in OpenL Studio and in OpenL Rule Services.
 *
 * @author Yury Molchan
 */
class ContainsChainWithFormulaTest {

    @TempDir
    private Path dir;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void theFormulaOfTheOtherColumnIsLookedUp(boolean executionMode) throws Exception {
        var rules = compile(executionMode);
        assertEquals("rule 1", TestUtils.invoke(rules, "lookup", (Object) new String[]{"B"}));
        assertEquals("rule 1", TestUtils.invoke(rules, "lookup", (Object) new String[]{"A"}));
        assertEquals("rule 2", TestUtils.invoke(rules, "lookup", (Object) new String[]{"X", "D"}));
        assertNull(TestUtils.invoke(rules, "lookup", (Object) new String[]{"X"}));
    }

    private Object compile(boolean executionMode) throws Exception {
        var workbook = dir.resolve("Rules.xlsx");
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Rules");
            row(sheet, 0, "Rules String lookup(String[] codes)");
            row(sheet, 1, "C1", "C2", "RET1");
            row(sheet, 2, "contains(codes, code) or contains(codes, linkedCode)", "linkedCode != \"Z\"", "result");
            row(sheet, 3, "String code", "String linkedCode", "String result");
            row(sheet, 4, "Code", "Linked Code", "Result");
            row(sheet, 5, "A", "= \"B\"", "rule 1");
            row(sheet, 6, "C", "D", "rule 2");
            try (OutputStream out = Files.newOutputStream(workbook)) {
                book.write(out);
            }
        }
        var factory = new RulesEngineFactory<>(workbook.toString());
        factory.setExecutionMode(executionMode);
        assertFalse(factory.getCompiledOpenClass().hasErrors(),
                () -> factory.getCompiledOpenClass().getAllMessages().toString());
        return factory.newEngineInstance();
    }

    private static void row(Sheet sheet, int index, String... values) {
        var row = sheet.createRow(index);
        for (var i = 0; i < values.length; i++) {
            row.createCell(i).setCellValue(values[i]);
        }
    }
}
