package org.openl.rules.testmethod.result;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class CollectionComparatorTest {

    @Test
    void elementsWithinPrecision() {
        var tolerance = new Tolerance.Delta(new BigDecimal("0.01"));
        var comparator = TestResultComparatorFactory.getComparator(List.class, tolerance);
        assertTrue(comparator.isEqual(List.of(1.0, 2.0), List.of(1.001, 2.0)));
        assertTrue(comparator.isEqual(List.of("1", "2"), List.of(1.001, 2.0)));
        assertFalse(comparator.isEqual(List.of(1.0, 2.0), List.of(1.02, 2.0)));
        assertFalse(comparator.isEqual(List.of(1.0), List.of(1.0, 2.0)));
    }

    @Test
    void elementsWithoutPrecision() {
        var comparator = TestResultComparatorFactory.getComparator(Set.class, null);
        assertTrue(comparator.isEqual(null, new ArrayList<>()));
        assertTrue(comparator.isEqual(List.of(0.1 + 0.2, 1), List.of(0.3, 1)));
        assertFalse(comparator.isEqual(List.of(1.0), List.of(1.001)));
        assertFalse(comparator.isEqual(List.of(1), null));
    }
}
