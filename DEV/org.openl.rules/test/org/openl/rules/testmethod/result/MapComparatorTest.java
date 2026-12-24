package org.openl.rules.testmethod.result;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

/**
 * @author Yury Molchan
 */
class MapComparatorTest {

    @Test
    void valuesWithinPrecision() {
        var tolerance = new Tolerance.Delta(new BigDecimal("0.01"));
        var comparator = TestResultComparatorFactory.getComparator(Map.class, tolerance);
        assertTrue(comparator.isEqual(Map.of("a", 1.0, "b", 2.0), Map.of("b", 2.0, "a", 1.001)));
        assertFalse(comparator.isEqual(Map.of("a", 1.0, "b", 2.0), Map.of("a", 1.02, "b", 2.0)));
        assertFalse(comparator.isEqual(Map.of("a", 1.0), Map.of("a", 1.0, "b", 2.0)));
        assertFalse(comparator.isEqual(Map.of("a", 1.0), Map.of("b", 1.0)));
    }

    @Test
    void valuesWithoutPrecision() {
        var comparator = TestResultComparatorFactory.getComparator(TreeMap.class, null);
        assertTrue(comparator.isEqual(null, new HashMap<>()));
        assertTrue(comparator.isEqual(Map.of("a", 0.1 + 0.2, "b", 1), Map.of("a", 0.3, "b", 1)));
        assertFalse(comparator.isEqual(Map.of("a", 1.0), Map.of("a", 1.001)));
        assertFalse(comparator.isEqual(Map.of("a", 1), null));
        assertFalse(comparator.isEqual(Map.of("a", 1), "a"));
    }
}
