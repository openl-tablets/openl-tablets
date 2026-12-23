package org.openl.rules.calc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static org.openl.gen.ByteCodeAnnotations.CLASS;
import static org.openl.gen.ByteCodeAnnotations.list;
import static org.openl.gen.ByteCodeAnnotations.of;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.engine.OpenLSystemProperties;
import org.openl.gen.ByteCodeAnnotations;
import org.openl.rules.TestUtils;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.source.impl.URLSourceCodeModule;

/**
 * A module with more cells than one Java class has room for properties still gives the beans of its spreadsheet
 * results: the bean of the table with these cells, and the bean of any spreadsheet result, which has the cells of
 * every table.
 *
 * @author Yury Molchan
 */
class LargeModuleSpreadsheetResultBeanTest {

    private static final int ROWS = 150;
    private static final int COLUMNS = 75;
    private static final String SCHEMA = "Lio/swagger/v3/oas/annotations/media/Schema;";
    private static final String LAST_GETTER = "getC" + (COLUMNS - 1) + "R" + (ROWS - 1);

    private static XlsModuleOpenClass module;
    private static SpreadsheetResult large;
    private static SpreadsheetResult small;

    @BeforeAll
    static void compile(@TempDir Path project) throws Exception {
        var table = new StringBuilder("---\ntable: Spreadsheet SpreadsheetResult large(Integer n)\n---\n\n| Step |");
        IntStream.range(0, COLUMNS).forEach(column -> table.append(" C").append(column).append(" |"));
        table.append("\n|---|").append("---|".repeat(COLUMNS)).append('\n');
        for (var row = 0; row < ROWS; row++) {
            table.append("| R").append(row).append(" |").append(" 1 |".repeat(COLUMNS - 1)).append(" = n |\n");
        }
        Files.writeString(project.resolve("large.md"), table);
        Files.writeString(project.resolve("small.md"), """
            ---
            table: Spreadsheet SpreadsheetResult small(Integer n)
            ---

            | Step  | Formula |
            |-------|---------|
            | Total | = n + 1 |
            """);
        var source = new URLSourceCodeModule(project.toString());
        source.setParams(Map.of(OpenLSystemProperties.GENERATED_BYTECODE_KEPT, true));
        var factory = new RulesEngineFactory<>(source);
        factory.setExecutionMode(true);
        assertFalse(factory.getCompiledOpenClass().hasErrors(),
                () -> factory.getCompiledOpenClass().getAllMessages().toString());
        module = (XlsModuleOpenClass) factory.getCompiledOpenClass().getOpenClass();
        var rules = factory.newEngineInstance();
        large = assertInstanceOf(SpreadsheetResult.class, TestUtils.invoke(rules, "large", 5));
        small = assertInstanceOf(SpreadsheetResult.class, TestUtils.invoke(rules, "small", 5));
    }

    @Test
    void convertsTheResultOfATableWithMoreCellsThanAClassHolds() throws Exception {
        var type = large.getCustomSpreadsheetResultOpenClass();
        var bean = type.createBean(large, null);

        assertEquals(5, bean.getClass().getMethod(LAST_GETTER).invoke(bean));
        assertEquals(1, bean.getClass().getMethod("getC0R0").invoke(bean));
        assertEquals(ROWS * COLUMNS, assertInstanceOf(SpreadsheetResultBean.class, bean).filledCells().size());
        var classes = type.getBeanClassesByteCode();
        var parts = Math.ceilDiv(ROWS * COLUMNS, SpreadsheetResultBeanByteCodeGenerator.PART_SIZE);
        assertEquals(parts + 1, classes.size());
        var name = bean.getClass().getName();
        assertEquals(name, classes.lastEntry().getKey());
        var partNames = IntStream.rangeClosed(1, parts).mapToObj(part -> name + "$Part" + part).toList();
        assertEquals(partNames, List.copyOf(classes.keySet()).subList(0, parts));
        var interfaces = Arrays.stream(bean.getClass().getInterfaces()).map(Class::getName).toList();
        assertTrue(interfaces.containsAll(partNames), interfaces::toString);
    }

    /**
     * The bean of any spreadsheet result has the cells of every table. Its schema is one of the schemas of the tables,
     * so each of its getters is hidden from the schema, in the interfaces that declare them too.
     */
    @Test
    void convertsAResultToTheBeanOfAnySpreadsheetResult() throws Exception {
        var type = module.getSpreadsheetResultOpenClassWithResolvedFieldTypes().toCustomSpreadsheetResultOpenClass();

        var bean = type.createBean(small, null);
        var largeBean = type.createBean(large, null);

        assertEquals(6, bean.getClass().getMethod("getFormulaTotal").invoke(bean));
        assertNull(bean.getClass().getMethod(LAST_GETTER).invoke(bean));
        assertEquals(5, largeBean.getClass().getMethod(LAST_GETTER).invoke(largeBean));
        var classes = type.getBeanClassesByteCode();
        assertTrue(classes.size() > 1);
        var beanClass = ByteCodeAnnotations.read(classes.lastEntry().getValue());
        assertEquals(2, list(of(beanClass, CLASS, SCHEMA).get("oneOf")).size());
        var part = ByteCodeAnnotations.read(classes.firstEntry().getValue());
        assertNull(of(part, CLASS, SCHEMA));
        var getters = part.keySet().stream().filter(name -> name.startsWith("get")).toList();
        assertEquals(SpreadsheetResultBeanByteCodeGenerator.PART_SIZE, getters.size());
        getters.forEach(getter -> assertEquals(Boolean.TRUE, of(part, getter, SCHEMA).get("hidden")));
    }
}
