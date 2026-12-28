package org.openl.rules.testmethod;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.rules.vm.SimpleRulesVM;
import org.openl.types.IOpenClass;

/**
 * The titles of a Test table whose expected elements are told apart by a key.
 */
class ExpectedElementsTest {

    @TempDir
    Path dir;

    @Test
    void keyOfTheExpectedElementsHasNoResultAndNoTitle() throws IOException {
        var file = dir.resolve("Keys.xlsx");
        try (var workbook = new XSSFWorkbook(); var out = Files.newOutputStream(file)) {
            var sheet = workbook.createSheet("Rules");
            row(sheet, 0, "Spreadsheet SpreadsheetResult rate(String make)");
            row(sheet, 1, "Step", "Value");
            row(sheet, 2, "Make", "= make");
            row(sheet, 4, "Spreadsheet SpreadsheetResult rateAll(String[] makes)");
            row(sheet, 5, "Step", "Value");
            row(sheet, 6, "Rates", "= rate(makes)");
            row(sheet, 8, "Test rateAll rateAllTest");
            row(sheet, 9, "makes", "_res_.$Rates._PK_", "_res_.$Rates.$Make");
            row(sheet, 10, "Makes", "Key", "Make");
            row(sheet, 11, "Ford, Ford", "k1", "Ford");
            row(sheet, 12, "", "k2", "Ford");
            sheet.addMergedRegion(new CellRangeAddress(11, 12, 0, 0));
            workbook.write(out);
        }

        var compiled = new RulesEngineFactory<>(file.toString()).getCompiledOpenClass();
        assertEquals(0, compiled.getAllMessages().size(), () -> compiled.getAllMessages().toString());
        var rules = compiled.getOpenClass();
        var env = new SimpleRulesVM().getRuntimeEnv();
        var results = (TestUnitsResults) rules.getMethod("rateAllTest", new IOpenClass[0])
                .invoke(rules.newInstance(env), new Object[0], env);

        assertEquals(0, results.getNumberOfFailures());
        assertArrayEquals(new String[]{"Make"}, results.getTestResultColumnDisplayNames());
        var compared = results.getTestUnits().getFirst().getComparisonResults();
        assertEquals(1, compared.size());
        assertArrayEquals(new String[]{"Ford", "Ford"}, (String[]) compared.getFirst().getExpectedValue());
    }

    private static void row(Sheet sheet, int index, String... values) {
        var row = sheet.createRow(index);
        for (var column = 0; column < values.length; column++) {
            row.createCell(column).setCellValue(values[column]);
        }
    }
}
