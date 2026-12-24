package org.openl.rules.helpers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.BigInteger;

import org.junit.jupiter.api.Test;

/**
 * @author Yury Molchan
 */
class IntRangeContainsTest {

    @Test
    void wholeNumbers() {
        var range = new IntRange("1-3");
        assertTrue(range.contains((Number) 1));
        assertTrue(range.contains((Number) 3L));
        assertTrue(range.contains((Number) (short) 2));
        assertFalse(range.contains((Number) 4));
        assertFalse(range.contains((Number) null));
    }

    @Test
    void fractionsAreComparedAsTheyAre() {
        var range = new IntRange("1-3");
        assertTrue(range.contains((Number) 2.5));
        assertTrue(range.contains((Number) 3.0));
        assertFalse(range.contains((Number) 3.5));
        assertFalse(range.contains((Number) 3.000001f));
        assertFalse(range.contains((Number) 0.5));
        assertTrue(range.contains(new BigDecimal("2.999999999999999999999")));
        assertFalse(range.contains(new BigDecimal("3.000000000000000000001")));

        var nonNegative = new IntRange("0 - 3");
        assertFalse(nonNegative.contains((Number) (-0.5)));

        var open = new IntRange("(1; 3)");
        assertTrue(open.contains((Number) 1.5));
        assertFalse(open.contains((Number) 1.0));
        assertFalse(open.contains((Number) 3.0));
    }

    @Test
    void doubleIsInRangeExactlyWhenItsDecimalValueIs() {
        var ranges = new IntRange[]{new IntRange("1-3"),
                new IntRange("(1; 3)"),
                new IntRange("[-3; -1)"),
                new IntRange("0"),
                new IntRange("<5"),
                new IntRange("5+"),
                new IntRange(Long.MIN_VALUE, Long.MAX_VALUE),
                new IntRange(Long.MAX_VALUE),
                new IntRange(Long.MIN_VALUE),
                new IntRange(9007199254740993L),
                new IntRange("(-9007199254740993; 9007199254740993)")};
        var values = new double[]{0.0, -0.0, Double.MIN_VALUE, -Double.MIN_VALUE, 0.5, -0.5, 1.0,
                Math.nextUp(1.0), Math.nextDown(1.0), 2.5, 3.0, Math.nextUp(3.0), Math.nextDown(3.0), -1.0,
                Math.nextUp(-1.0), Math.nextDown(-1.0), -3.0, Math.nextDown(-3.0), 5.0, 4.999999, 5.000001,
                9007199254740992.0, 9007199254740994.0, -9007199254740992.0, -9007199254740994.0, 0x1p63,
                Math.nextDown(0x1p63), Math.nextUp(0x1p63), -0x1p63, Math.nextUp(-0x1p63), Math.nextDown(-0x1p63),
                1e30, -1e30, Double.MAX_VALUE, -Double.MAX_VALUE};
        for (var range : ranges) {
            for (var value : values) {
                assertEquals(range.contains(new BigDecimal(value)),
                        range.contains((Number) value),
                        () -> value + " in " + range);
            }
        }
    }

    @Test
    void notANumberIsInNoRange() {
        assertFalse(new IntRange("0-5").contains((Number) Double.NaN));
        assertFalse(new IntRange("0-5").contains((Number) Float.NaN));
        assertFalse(new IntRange("<5").contains((Number) Double.NaN));
    }

    @Test
    void infinitiesAndLargeNumbers() {
        assertTrue(new IntRange("5+").contains((Number) Double.POSITIVE_INFINITY));
        assertFalse(new IntRange("5+").contains((Number) Double.NEGATIVE_INFINITY));
        assertTrue(new IntRange("<5").contains((Number) Double.NEGATIVE_INFINITY));
        assertFalse(new IntRange("1-3").contains((Number) Double.POSITIVE_INFINITY));
        assertTrue(new IntRange("5+").contains((Number) 1e30));
        // 2^64 + 2 is 2 in a long
        assertFalse(new IntRange("1-3").contains(new BigDecimal("18446744073709551618")));
        assertTrue(new IntRange("5+").contains(new BigDecimal("1E+30")));
    }

    @Test
    void wholeNumbersBeyondALong() {
        // 2^64 + 2 is 2 in a long
        var large = new BigInteger("18446744073709551618");
        assertFalse(new IntRange("1-3").contains(large));
        assertTrue(new IntRange("5+").contains(large));
        assertTrue(new IntRange("5+").contains((Number) large));
        assertFalse(new IntRange("<5").contains(large));
        assertTrue(new IntRange("<5").contains(large.negate()));
        assertFalse(new IntRange("5+").contains(large.negate()));
        assertTrue(new IntRange("1-3").contains(BigInteger.TWO));
        assertFalse(new IntRange("1-3").contains((BigInteger) null));
    }

    @Test
    void castOfANumberBeyondALongGivesTheNearestLong() {
        var large = new BigInteger("18446744073709551618");
        assertEquals(new IntRange(Long.MAX_VALUE), IntRange.cast(large, null));
        assertEquals(new IntRange(Long.MIN_VALUE), IntRange.cast(large.negate(), null));
        assertEquals(new IntRange(Long.MAX_VALUE), IntRange.cast(new BigDecimal("1E+30"), null));
        assertEquals(new IntRange(Long.MIN_VALUE), IntRange.cast(new BigDecimal("-1E+30"), null));
        assertEquals(new IntRange(Long.MAX_VALUE), IntRange.cast(1e30, null));
        assertEquals(new IntRange(7), IntRange.cast(BigInteger.valueOf(7), null));
        assertEquals(new IntRange(7), IntRange.cast(new BigDecimal("7.9"), null));
        assertEquals(new IntRange(-7), IntRange.cast(new BigDecimal("-7.9"), null));
    }

    @Test
    void castToARangeOfDecimalsKeepsTheBounds() {
        var below = DoubleRange.autocast(new IntRange("<5"), null);
        assertEquals(new DoubleRange("<5"), below);
        assertTrue(below.contains(4.5));
        assertFalse(below.contains(5.0));
        assertTrue(below.contains(-1e30));
        assertTrue(below.contains(Double.NEGATIVE_INFINITY));

        var from = DoubleRange.autocast(new IntRange("5+"), null);
        assertEquals(new DoubleRange("5+"), from);
        assertTrue(from.contains(1e30));
        assertTrue(from.contains(Double.POSITIVE_INFINITY));

        assertEquals(new DoubleRange("(1; 3]"), DoubleRange.autocast(new IntRange("(1; 3]"), null));
        assertEquals(new DoubleRange("[1; 3)"), DoubleRange.autocast(new IntRange("[1; 3)"), null));
        assertEquals(new DoubleRange("1-3"), DoubleRange.autocast(new IntRange("1-3"), null));
        assertEquals(new DoubleRange(3), DoubleRange.autocast(new IntRange(3), null));
    }
}
