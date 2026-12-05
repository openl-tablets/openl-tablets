package org.openl.binding.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class NumericStringComparatorTest {

    /** The cases are those of the comparable string, which compares the same way. */
    @ParameterizedTest
    @MethodSource("org.openl.binding.impl.NumericComparableStringTest#testCompare")
    void testCompare(String left, String right, int expectedSign) {
        assertEquals(expectedSign, Integer.signum(compare(left, right)));
    }

    private int compare(String a, String b) {
        var result = NumericStringComparator.INSTANCE.compare(a, b);
        var inverse = NumericStringComparator.INSTANCE.compare(b, a);
        assertFalse(result < 0 && inverse <= 0);
        assertFalse(result > 0 && inverse >= 0);
        assertFalse(result == 0 && inverse != 0);
        if (result == 0) {
            assertEquals(NumericStringComparator.hashCode(a), NumericStringComparator.hashCode(b));
            assertEquals(0, inverse);
        }
        return result;
    }

}
