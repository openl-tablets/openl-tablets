package org.openl.rules.dt.algorithm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.TestUtils;
import org.openl.rules.runtime.RulesEngineFactory;

/**
 * A condition whose expression is the tested value and whose parameters are a flag and a list selects a rule when the
 * value is in the list and the flag is {@code true}, or when the value is not in the list and the flag is
 * {@code false}. A rule with an empty flag checks that the value is in the list.
 *
 * @author Yury Molchan
 */
class InOrNotInArrayConditionTest {

    private static Object rules;

    @BeforeAll
    static void compile(@TempDir Path dir) throws Exception {
        var workbook = dir.resolve("Rules.xlsx");
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Rules");
            var row = table(sheet,
                    0,
                    "inOrNotIn",
                    new String[] {"true", "A,B", "in A B"},
                    new String[] {"false", "C,E", "not C E"},
                    new String[] {"", "E", "in E"});
            table(sheet, row, "notInFirst", new String[] {"false", "C", "not C"}, new String[] {"true", "C", "in C"});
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
    void aValueInTheListOfAnInRule() {
        assertEquals("in A B", TestUtils.invoke(rules, "inOrNotIn", "A"));
        assertEquals("in A B", TestUtils.invoke(rules, "inOrNotIn", "B"));
    }

    @Test
    void aValueInTheListOfANotInRule() {
        assertNull(TestUtils.invoke(rules, "inOrNotIn", "C"));
        assertEquals("in E", TestUtils.invoke(rules, "inOrNotIn", "E"));
    }

    @Test
    void aValueInNoList() {
        assertEquals("not C E", TestUtils.invoke(rules, "inOrNotIn", "D"));
    }

    @Test
    void aNotInRuleBeforeAnInRuleOfTheSameValue() {
        assertEquals("in C", TestUtils.invoke(rules, "notInFirst", "C"));
        assertEquals("not C", TestUtils.invoke(rules, "notInFirst", "A"));
    }

    /**
     * Writes a Rules table whose rules give the flag, the list and the result.
     *
     * @return the row after the table
     */
    private static int table(Sheet sheet, int row, String name, String[]... rules) {
        row(sheet, row++, "Rules String " + name + "(String code)");
        row(sheet, row, "C1", "", "RET1");
        sheet.addMergedRegion(new CellRangeAddress(row, row, 0, 1));
        row(sheet, ++row, "code", "", "result");
        sheet.addMergedRegion(new CellRangeAddress(row, row, 0, 1));
        row(sheet, ++row, "Boolean isIn", "String[] values", "String result");
        row(sheet, ++row, "In", "Values", "Result");
        for (var rule : rules) {
            row(sheet, ++row, rule);
        }
        return row + 2;
    }

    private static void row(Sheet sheet, int index, String... values) {
        var row = sheet.createRow(index);
        for (var i = 0; i < values.length; i++) {
            row.createCell(i).setCellValue(values[i]);
        }
    }
}
