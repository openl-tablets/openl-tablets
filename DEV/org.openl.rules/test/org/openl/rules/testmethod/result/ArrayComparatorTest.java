package org.openl.rules.testmethod.result;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;

class ArrayComparatorTest {
    @Test
    void test() {
        var comparator = new ArrayComparator(Integer.class, null);

        assertTrue(comparator.isEqual(null, null));
        Integer[] intArray = {1, 2};
        assertFalse(comparator.isEqual(intArray, null));

        assertFalse(comparator.isEqual(null, intArray));

        assertTrue(comparator.isEqual(intArray, intArray));
    }

    @Test
    void eachElementIsComparedToItsOwnFigures() {
        var figures = Map.<Integer, Tolerance>of(0, new Tolerance.ExpectedFigures(0),
                1, new Tolerance.ExpectedFigures(3));
        var comparator = new ArrayComparator(Double.class, new Tolerance.Elements(figures));

        assertTrue(comparator.isEqual(new Double[]{2.0, 3.001}, new Double[]{2.004, 3.001}));
        assertFalse(comparator.isEqual(new Double[]{2.0, 3.0}, new Double[]{2.0, 3.001}));
        // an element without written figures
        assertFalse(comparator.isEqual(new Double[]{2.0, 3.0, 1.25}, new Double[]{2.0, 3.0, 1.35}));
    }

    @Test
    void figuresOfElementsAreNotTheFiguresOfANumber() {
        var elements = new Tolerance.Elements(Map.of());

        assertThrows(IllegalArgumentException.class,
                () -> TestResultComparatorFactory.getComparator(Double.class, elements));
    }
}
