package org.openl.rules.table.properties.def;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * @author Yury Molchan
 */
class TablePropertyDefinitionUtilsTest {

    private static final String PACKAGE = "spreadsheetResultPackage";
    private static final String DEFAULT_PACKAGE = "org.openl.generated.spreadsheetresults";
    private static final String PRIORITY = "priority";

    @Test
    void differentValuesKeepTheOneThatIsNotDefault() {
        assertEquals(Map.of(PACKAGE, "com.a"), merge(DEFAULT_PACKAGE, "com.a"));
        assertEquals(Map.of(PACKAGE, "com.a"), merge("com.a", DEFAULT_PACKAGE));
    }

    @Test
    void differentNumbersKeepTheOneThatIsNotDefault() {
        assertEquals(Map.of(PRIORITY, 5), mergePriority(0, 5));
        assertEquals(Map.of(PRIORITY, 5), mergePriority(5, 0));
    }

    @Test
    void differentValuesKeepTheSmallerOne() {
        assertEquals(Map.of(PACKAGE, "com.a"), merge("com.a", "com.b"));
        assertEquals(Map.of(PACKAGE, "com.a"), merge("com.b", "com.a"));
    }

    @Test
    void differentValuesThatCannotBeComparedFail() {
        assertThrows(IllegalStateException.class, () -> merge("com.a", 1));
    }

    @Test
    void absentValueTakesTheOtherOne() {
        assertEquals(Map.of(PACKAGE, "com.a"),
                TablePropertyDefinitionUtils.mergeGlobalProperties(Map.of(), Map.of(PACKAGE, "com.a")));
    }

    private static Map<String, Object> merge(Object v1, Object v2) {
        return TablePropertyDefinitionUtils.mergeGlobalProperties(Map.of(PACKAGE, v1), Map.of(PACKAGE, v2));
    }

    private static Map<String, Object> mergePriority(Integer v1, Integer v2) {
        return TablePropertyDefinitionUtils.mergeGlobalProperties(Map.of(PRIORITY, v1), Map.of(PRIORITY, v2));
    }
}
