package org.openl.rules.dt.algorithm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.TestUtils;
import org.openl.rules.runtime.RulesEngineFactory;

/**
 * Conditions {@code input > limit} and {@code input <= limit} of a Rules table give the rules the comparison gives,
 * when the rules are found through an index.
 *
 * @author Yury Molchan
 */
class RelationIndexBoundsTest {

    private static Object rules;

    @BeforeAll
    static void compile(@TempDir Path dir) throws Exception {
        var workbook = dir.resolve("Rules.xlsx");
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Rules");
            var row = 0;
            row = table(sheet, row, "BigDecimal", "bigDecimalAbove", ">", "2.5", "1.5");
            row = table(sheet, row, "BigDecimal", "bigDecimalUpTo", "<=", "1.5", "2.5");
            row = table(sheet, row, "String", "stringAbove", ">", "b", "abc");
            row = table(sheet, row, "String", "stringUpTo", "<=", "abc", "b");
            row = table(sheet, row, "Date", "dateAbove", ">", "01/01/2021", "01/01/2020");
            row = table(sheet, row, "Date", "dateUpTo", "<=", "01/01/2020", "01/01/2021");
            row = table(sheet, row, "Integer", "intUpTo", "<=", "5", "2147483647");
            row = table(sheet, row, "Integer", "intAbove", ">", "2147483647", "5");
            row = table(sheet, row, "Long", "longUpTo", "<=", "5", "9223372036854775807");
            row = table(sheet, row, "Short", "shortUpTo", "<=", "5", "32767");
            row = table(sheet, row, "Byte", "byteUpTo", "<=", "5", "127");
            row = between(sheet, row, "BigDecimal", "bigDecimalBetween", "1.5", "2.5");
            row = between(sheet, row, "Integer", "intBetween", "5", "2147483647");
            between(sheet, row, "Integer", "intAboveTheLargest", "2147483647", "2147483647");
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
    void bigDecimalBetweenTwoValuesOfTheScaleOfTheLimit() {
        var value = new BigDecimal("1.55");
        assertEquals("1.5", TestUtils.invoke(rules, "bigDecimalAbove", value));
        assertEquals("2.5", TestUtils.invoke(rules, "bigDecimalUpTo", value));
    }

    @Test
    void bigDecimalBetweenTwoLimits() {
        assertEquals("1.5..2.5", TestUtils.invoke(rules, "bigDecimalBetween", new BigDecimal("1.55")));
        assertNull(TestUtils.invoke(rules, "bigDecimalBetween", new BigDecimal("2.55")));
    }

    @Test
    void upToTheLargestValueOfTheType() {
        assertEquals("2147483647", TestUtils.invoke(rules, "intUpTo", 7));
        assertEquals("2147483647", TestUtils.invoke(rules, "intUpTo", Integer.MAX_VALUE));
        assertEquals("5", TestUtils.invoke(rules, "intUpTo", 5));
        assertEquals("9223372036854775807", TestUtils.invoke(rules, "longUpTo", 7L));
        assertEquals("32767", TestUtils.invoke(rules, "shortUpTo", (short) 7));
        assertEquals("127", TestUtils.invoke(rules, "byteUpTo", (byte) 7));
    }

    @Test
    void aboveTheLargestValueOfTheType() {
        assertEquals("5", TestUtils.invoke(rules, "intAbove", Integer.MAX_VALUE));
        assertNull(TestUtils.invoke(rules, "intAbove", 5));
    }

    @Test
    void betweenALimitAndTheLargestValueOfTheType() {
        assertEquals("5..2147483647", TestUtils.invoke(rules, "intBetween", 7));
        assertEquals("5..2147483647", TestUtils.invoke(rules, "intBetween", Integer.MAX_VALUE));
        assertNull(TestUtils.invoke(rules, "intBetween", 5));
        assertNull(TestUtils.invoke(rules, "intAboveTheLargest", Integer.MAX_VALUE));
    }

    @Test
    void stringThatStartsWithTheLimit() {
        assertEquals("abc", TestUtils.invoke(rules, "stringAbove", "abcd"));
        assertEquals("b", TestUtils.invoke(rules, "stringUpTo", "abcd"));
    }

    @Test
    void dateWithATimeOfDay() {
        var value = new Date(new GregorianCalendar(2020, Calendar.JANUARY, 1).getTimeInMillis() + 1);
        assertEquals("01/01/2020", TestUtils.invoke(rules, "dateAbove", value));
        assertEquals("01/01/2021", TestUtils.invoke(rules, "dateUpTo", value));
    }

    /**
     * Writes a Rules table that returns the limit of the first rule whose condition {@code input <op> limit} holds.
     *
     * @return the row after the table
     */
    private static int table(Sheet sheet, int row, String type, String name, String operator, String... limits) {
        row(sheet, row++, "Rules String " + name + "(" + type + " input)");
        row(sheet, row++, "C1", "RET1");
        row(sheet, row++, "input " + operator + " limit", "result");
        row(sheet, row++, type + " limit", "String result");
        row(sheet, row++, "Limit", "Result");
        for (var limit : limits) {
            row(sheet, row++, limit, limit);
        }
        return row + 1;
    }

    /**
     * Writes a Rules table with the condition {@code min < input and input <= max}.
     *
     * @return the row after the table
     */
    private static int between(Sheet sheet, int row, String type, String name, String min, String max) {
        row(sheet, row++, "Rules String " + name + "(" + type + " input)");
        row(sheet, row, "C1", "", "RET1");
        sheet.addMergedRegion(new CellRangeAddress(row, row, 0, 1));
        row(sheet, ++row, "min < input and input <= max", "", "result");
        sheet.addMergedRegion(new CellRangeAddress(row, row, 0, 1));
        row(sheet, ++row, type + " min", type + " max", "String result");
        row(sheet, ++row, "Min", "Max", "Result");
        row(sheet, ++row, min, max, min + ".." + max);
        return row + 2;
    }

    private static void row(Sheet sheet, int index, String... values) {
        var row = sheet.createRow(index);
        for (var i = 0; i < values.length; i++) {
            row.createCell(i).setCellValue(values[i]);
        }
    }
}
