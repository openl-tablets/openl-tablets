package org.openl.rules.dt.algorithm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.OutputStream;
import java.lang.reflect.Array;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.rules.TestUtils;
import org.openl.rules.dt.DecisionTable;
import org.openl.rules.dt.algorithm.evaluator.EqualsIndexedEvaluator;
import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.types.IOpenClass;

/**
 * A condition that compares a column with an element of an array of the input, such as
 * {@code policy.grid[0][1].code == code}, finds its rules through an index, and finds the rules the comparison gives.
 *
 * @author Yury Molchan
 */
class IndexedPathConditionTest {

    private static Object rules;
    private static IOpenClass module;

    @BeforeAll
    static void compile(@TempDir Path dir) throws Exception {
        var workbook = dir.resolve("Rules.xlsx");
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Rules");
            var row = 0;
            row = rows(sheet, row, List.of(List.of("Datatype Item"), List.of("String", "code")));
            row = rows(sheet, row, List.of(List.of("Datatype Policy"), List.of("Item[]", "items"),
                    List.of("Item[][]", "grid")));
            row = table(sheet, row, "byElement(Item[] items)", "items[1].code == code");
            row = table(sheet, row, "byNestedElement(Item[][] grid)", "grid[0][1].code == code");
            row = table(sheet, row, "byElementOfField(Policy policy)", "policy.items[1].code == code");
            row = table(sheet, row, "byNestedElementOfField(Policy policy)", "policy.grid[0][1].code == code");
            table(sheet, row, "byElementAtInput(Item[] items, int n)", "items[n].code == code");
            try (OutputStream out = Files.newOutputStream(workbook)) {
                book.write(out);
            }
        }
        var factory = new RulesEngineFactory<>(workbook.toString());
        assertFalse(factory.getCompiledOpenClass().hasErrors(),
                () -> factory.getCompiledOpenClass().getAllMessages().toString());
        module = factory.getCompiledOpenClass().getOpenClass();
        rules = factory.newEngineInstance();
    }

    @ParameterizedTest
    @ValueSource(strings = {"byElement", "byNestedElement", "byElementOfField", "byNestedElementOfField"})
    void anElementAtALiteralIndexIsLookedUpInAnIndex(String table) {
        assertInstanceOf(EqualsIndexedEvaluator.class, conditionEvaluator(table));
    }

    @Test
    void anElementAtAnIndexOfTheInputIsComparedRuleByRule() {
        assertFalse(conditionEvaluator("byElementAtInput") instanceof EqualsIndexedEvaluator);

        assertEquals("b", atInput(items("a", "b"), 1));
        assertEquals("a", atInput(items("a", "b"), 0));
        assertNull(atInput(items("x", "y"), 0));
    }

    @Test
    void findsTheRuleOfTheElement() {
        assertEquals("b", TestUtils.invoke(rules, "byElement", (Object) items("a", "b", "c")));
        assertNull(TestUtils.invoke(rules, "byElement", (Object) items("a", "x", "c")));

        var grid = grid(items("a", "c", "b"), items("b", "a"));
        assertEquals("c", TestUtils.invoke(rules, "byNestedElement", (Object) grid));

        var policy = module.findType("Policy").newInstance(null);
        set(policy, "items", items("c", "a"));
        set(policy, "grid", grid);
        assertEquals("a", TestUtils.invoke(rules, "byElementOfField", policy));
        assertEquals("c", TestUtils.invoke(rules, "byNestedElementOfField", policy));
    }

    private static Object atInput(Object items, int index) {
        return TestUtils.invoke(rules,
                "byElementAtInput",
                new Class<?>[]{items.getClass(), int.class},
                new Object[]{items, index});
    }

    private static Object conditionEvaluator(String table) {
        var method = module.getMethods().stream().filter(m -> m.getName().equals(table)).findFirst().orElseThrow();
        return ((DecisionTable) method).getConditionRows()[0].getConditionEvaluator();
    }

    private static Object items(String... codes) {
        var type = module.findType("Item");
        var items = Array.newInstance(type.getInstanceClass(), codes.length);
        for (var i = 0; i < codes.length; i++) {
            var item = type.newInstance(null);
            set(item, "code", codes[i]);
            Array.set(items, i, item);
        }
        return items;
    }

    private static Object grid(Object... rows) {
        var grid = Array.newInstance(rows[0].getClass(), rows.length);
        for (var i = 0; i < rows.length; i++) {
            Array.set(grid, i, rows[i]);
        }
        return grid;
    }

    private static void set(Object target, String field, Object value) {
        module.findType(target.getClass().getSimpleName()).getField(field).set(target, value, null);
    }

    /**
     * Writes a Rules table that returns the code of the first rule whose condition holds.
     *
     * @return the row after the table
     */
    private static int table(Sheet sheet, int row, String signature, String condition) {
        return rows(sheet, row, List.of(List.of("Rules String " + signature),
                List.of("C1", "RET1"),
                List.of(condition, "result"),
                List.of("String code", "String result"),
                List.of("Code", "Result"),
                List.of("a", "a"),
                List.of("b", "b"),
                List.of("c", "c")));
    }

    private static int rows(Sheet sheet, int row, List<List<String>> rows) {
        for (var values : rows) {
            var cells = sheet.createRow(row++);
            for (var i = 0; i < values.size(); i++) {
                cells.createCell(i).setCellValue(values.get(i));
            }
        }
        return row + 1;
    }
}
