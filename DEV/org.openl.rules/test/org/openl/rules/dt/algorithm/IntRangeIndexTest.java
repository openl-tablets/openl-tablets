package org.openl.rules.dt.algorithm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.TestUtils;
import org.openl.rules.dt.DecisionTable;
import org.openl.rules.dt.algorithm.evaluator.ARangeIndexEvaluator;
import org.openl.rules.helpers.IntRange;
import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.types.IOpenClass;

/**
 * A condition with ranges of whole numbers finds the rule whose range holds the input exactly, whether an index
 * finds the rule or each rule is checked one by one.
 *
 * @author Yury Molchan
 */
class IntRangeIndexTest {

    /** Ranges that cover every number once, with each kind of bound. */
    private static final String[] RANGES = {"<1", "1-3", "(3;5)", "[5;7)", "7+"};

    private static Object rules;
    private static IOpenClass module;

    @BeforeAll
    static void compile(@TempDir Path dir) throws Exception {
        var workbook = dir.resolve("IntRangeIndex.xlsx");
        try (var book = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(workbook)) {
            var sheet = book.createSheet("Rules");
            var row = 1;
            for (var type : List.of("Double", "Float", "BigDecimal", "Long", "BigInteger")) {
                row = table(sheet, row, type, type + "InRange", "");
                row = table(sheet, row, type, type + "InRangeByRows", "= ");
            }
            book.write(out);
        }
        var factory = new RulesEngineFactory<>(workbook.toString());
        assertFalse(factory.getCompiledOpenClass().hasErrors(),
                () -> factory.getCompiledOpenClass().getAllMessages().toString());
        module = factory.getCompiledOpenClass().getOpenClass();
        rules = factory.newEngineInstance();
    }

    @Test
    void doubleInput() {
        var whole = new double[]{0, 1, 3, 5, 7};
        var values = Arrays.stream(whole)
                .flatMap(x -> Arrays.stream(new double[]{Math.nextDown(x), x, Math.nextUp(x), x + 0.5}))
                .boxed()
                .toList();
        values.forEach(value -> assertRule("Double", value));
        List.of(-1e30, 1e30, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, Double.NaN)
                .forEach(value -> assertRule("Double", value));
    }

    @Test
    void floatInput() {
        for (var x : new float[]{0, 1, 3, 5, 7}) {
            for (var value : new float[]{Math.nextDown(x), x, Math.nextUp(x), x + 0.5f}) {
                assertRule("Float", value);
            }
        }
        List.of(-1e30f, 1e30f, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NaN)
                .forEach(value -> assertRule("Float", value));
    }

    @Test
    void bigDecimalInput() {
        for (var value : List.of("0.5", "1", "2.5", "3", "3.5", "4.999", "5", "6.5", "7", "-1E+30", "1E+30",
                "18446744073709551618", "-18446744073709551614")) {
            assertRule("BigDecimal", new BigDecimal(value));
        }
    }

    @Test
    void longInput() {
        for (var value : new long[]{Long.MIN_VALUE, 0, 1, 2, 3, 4, 5, 6, 7, 8, Long.MAX_VALUE - 1, Long.MAX_VALUE}) {
            assertRule("Long", value);
        }
    }

    /** 2<sup>64</sup> + 2 is 2 when it is cut to a long, and its negative with 2 added is 2 as well. */
    @Test
    void bigIntegerInput() {
        for (var value : List.of("0", "1", "3", "4", "5", "6", "7", "9223372036854775806", "9223372036854775808",
                "18446744073709551618", "-18446744073709551614", "-9223372036854775809")) {
            assertRule("BigInteger", new BigInteger(value));
        }
    }

    @Test
    void indexIsUsed() {
        for (var type : List.of("Double", "Float", "BigDecimal", "Long", "BigInteger")) {
            var method = module.getMethods()
                    .stream()
                    .filter(m -> m.getName().equals(type + "InRange"))
                    .findFirst()
                    .orElseThrow();
            assertInstanceOf(ARangeIndexEvaluator.class,
                    ((DecisionTable) method).getConditionRows()[0].getConditionEvaluator());
        }
    }

    private static void assertRule(String type, Number value) {
        var expected = Arrays.stream(RANGES).filter(range -> new IntRange(range).contains(value)).findFirst();
        assertEquals(expected.orElse(null),
                TestUtils.invoke(rules, type + "InRange", value),
                type + " in an index: " + value);
        assertEquals(expected.orElse(null),
                TestUtils.invoke(rules, type + "InRangeByRows", value),
                type + " by rows: " + value);
    }

    /**
     * Writes a Rules table that returns the first range that holds the input.
     *
     * @param prefix {@code "= "} writes each range as a formula: no index holds it, so the condition checks the rule
     * @return the row after the table
     */
    private static int table(Sheet sheet, int row, String type, String name, String prefix) {
        row(sheet, row++, "Rules String " + name + "(" + type + " input)");
        row(sheet, row++, "C1", "RET1");
        row(sheet, row++, "input", "result");
        row(sheet, row++, "IntRange range", "String result");
        row(sheet, row++, "Range", "Result");
        for (var range : RANGES) {
            row(sheet, row++, prefix.isEmpty() ? range : "= new IntRange(\"" + range + "\")", range);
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
