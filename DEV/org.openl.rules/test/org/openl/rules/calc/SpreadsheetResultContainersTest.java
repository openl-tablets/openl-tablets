package org.openl.rules.calc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.runtime.RulesEngineFactory;

/**
 * Spreadsheet results are converted inside the collections and the maps that cannot make a copy of their class.
 *
 * @author Yury Molchan
 */
class SpreadsheetResultContainersTest {

    private static final Map<String, Object> PLAIN = Map.of("Premium", 100);

    @TempDir
    Path project;

    private static SpreadsheetResult result() {
        return new SpreadsheetResult(new Object[][]{{100}},
                new String[]{"Premium"},
                new String[]{"Value"},
                new String[]{"Premium"},
                new String[]{"Value"},
                Map.of());
    }

    @Test
    void resultsInAnImmutableListAreConverted() {
        var converted = SpreadsheetResult.convertSpreadsheetResult(List.of(result()), null);

        assertInstanceOf(ArrayList.class, converted);
        assertEquals(List.of(PLAIN), converted);
    }

    @Test
    void resultsInAFixedSizeListAndInASetAreConverted() {
        var list = SpreadsheetResult.convertSpreadsheetResult(Arrays.asList(result(), null), null);
        var set = SpreadsheetResult.convertSpreadsheetResult(Set.of(result()), null);

        assertEquals(Arrays.asList(PLAIN, null), list);
        assertInstanceOf(LinkedHashSet.class, set);
        assertEquals(Set.of(PLAIN), set);
    }

    @Test
    void resultsInAnEnumMapAreConverted() {
        var map = new EnumMap<RoundingMode, Object>(RoundingMode.class);
        map.put(RoundingMode.UP, List.of(result()));

        var converted = SpreadsheetResult.convertSpreadsheetResult(map, null);

        assertInstanceOf(LinkedHashMap.class, converted);
        assertEquals(Map.of(RoundingMode.UP, List.of(PLAIN)), converted);
    }

    @Test
    void containerOfTheRequestedTypeIsConverted() {
        var converted = SpreadsheetResult.convertSpreadsheetResult(List.of(result()), List.class, null, null);

        assertEquals(List.of(PLAIN), converted);
    }

    @Test
    void containerStaysWhenItsCopyDoesNotFitTheRequestedType() {
        var map = new EnumMap<RoundingMode, Object>(RoundingMode.class);
        map.put(RoundingMode.UP, result());
        var list = Collections.singletonList(result());

        assertSame(map, SpreadsheetResult.convertSpreadsheetResult(map, EnumMap.class, null, null));
        assertSame(list, SpreadsheetResult.convertSpreadsheetResult(list, list.getClass(), null, null));
        // the type of the value is not known, so the value keeps its class
        assertSame(map, SpreadsheetResult.convertSpreadsheetResult(map, null, null, null));
        assertSame(list, SpreadsheetResult.convertSpreadsheetResult(list, null, null, null));
    }

    @Test
    void beansInAnImmutableListStayAsTheyAre() {
        var list = List.of("a");

        assertSame(list, SpreadsheetResult.convertBeansToSpreadsheetResults(list, Map.of()));
    }

    @Test
    void resultsInTheContainersOfABeanAreConverted() throws Exception {
        Files.writeString(project.resolve("calc.md"), """
            ---
            table: Spreadsheet SpreadsheetResult calc(Object list, Object map)
            ---

            | Step | Formula |
            |------|---------|
            | List | = list  |
            | Map  | = map   |
            """);
        Files.writeString(project.resolve("inner.md"), """
            ---
            table: Spreadsheet SpreadsheetResult inner()
            ---

            | Step    | Formula |
            |---------|---------|
            | Premium | = 100   |
            """);
        var factory = new RulesEngineFactory<>(project.toString());
        factory.setExecutionMode(true);
        var rules = factory.newEngineInstance();
        var inner = rules.getClass().getMethod("inner").invoke(rules);
        var map = new EnumMap<RoundingMode, Object>(RoundingMode.class);
        map.put(RoundingMode.UP, inner);
        var result = (SpreadsheetResult) rules.getClass()
                .getMethod("calc", Object.class, Object.class)
                .invoke(rules, List.of(inner), map);

        var bean = result.getCustomSpreadsheetResultOpenClass().createBean(result, null);

        var list = (List<?>) bean.getClass().getMethod("getList").invoke(bean);
        var values = (Map<?, ?>) bean.getClass().getMethod("getMap").invoke(bean);
        assertEquals(100, premiumOf(list.getFirst()));
        assertEquals(100, premiumOf(values.get(RoundingMode.UP)));
    }

    private static Object premiumOf(Object innerBean) throws ReflectiveOperationException {
        return innerBean.getClass().getMethod("getPremium").invoke(innerBean);
    }
}
