package org.openl.rules.dt.algorithm;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.TestUtils;
import org.openl.rules.runtime.RulesEngineFactory;

/**
 * A rule whose list of values names the same value twice is collected once for that value.
 *
 * @author Yury Molchan
 */
class RepeatedListValueTest {

    private static Object rules;

    @BeforeAll
    static void compile(@TempDir Path dir) throws Exception {
        var workbook = dir.resolve("Rules.xlsx");
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Rules");
            var row = table(sheet, 0, "String", "collectCodes", "A,A", "B,C", "", "D,E");
            row = table(sheet, row, "Double", "collectNumbers", "1.0,1.0000000000000002", "2,3", "", "4,5");
            row(sheet, row++, "Rules String[] collectWhen(String input, Boolean flag)");
            row(sheet, row++, "C1", "CRET1");
            row(sheet, row++, "flag and contains(values, input)", "result");
            row(sheet, row++, "String[] values", "String result");
            row(sheet, row++, "Values", "Result");
            row(sheet, row++, "A,A,B", "rule 1");
            row(sheet, row++, "", "rule 2");
            row(sheet, row++, "", "rule 3");
            row(sheet, row, "C", "rule 4");
            try (OutputStream out = Files.newOutputStream(workbook)) {
                book.write(out);
            }
        }
        var factory = new RulesEngineFactory<>(workbook.toString());
        assertFalse(factory.getCompiledOpenClass().hasErrors(),
                () -> factory.getCompiledOpenClass().getAllMessages().toString());
        rules = factory.newEngineInstance();
    }

    @Test
    void aRepeatedText() {
        assertArrayEquals(new String[]{"rule 1", "rule 3"}, TestUtils.invoke(rules, "collectCodes", "A"));
        assertArrayEquals(new String[]{"rule 2", "rule 3"}, TestUtils.invoke(rules, "collectCodes", "C"));
    }

    @Test
    void numbersThatDifferOnlyInTheLastDigit() {
        assertArrayEquals(new String[]{"rule 1", "rule 3"}, TestUtils.invoke(rules, "collectNumbers", 1.0));
    }

    @Test
    void aRepeatedTextOfAConditionWithACheckOfTheInputs() {
        assertArrayEquals(new String[]{"rule 1", "rule 2", "rule 3"},
                TestUtils.invoke(rules, "collectWhen", "A", true));
    }

    /**
     * Writes a Rules table that collects the names of the rules whose list has the input.
     *
     * @return the row after the table
     */
    private static int table(Sheet sheet, int row, String type, String name, String... lists) {
        row(sheet, row++, "Rules String[] " + name + "(" + type + " input)");
        row(sheet, row++, "C1", "CRET1");
        row(sheet, row++, "input", "result");
        row(sheet, row++, type + "[] values", "String result");
        row(sheet, row++, "Values", "Result");
        for (var i = 0; i < lists.length; i++) {
            row(sheet, row++, lists[i], "rule " + (i + 1));
        }
        return row + 1;
    }

    private static void row(Sheet sheet, int index, String... values) {
        var row = sheet.createRow(index);
        for (var i = 0; i < values.length; i++) {
            row.createCell(i).setCellValue(values[i]);
        }
    }
}
