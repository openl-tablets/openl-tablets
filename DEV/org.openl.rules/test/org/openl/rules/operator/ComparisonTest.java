package org.openl.rules.operator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.Date;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ComparisonTest {

    @Test
    void strictComparisonOfDateArraysChecksEachInstant() {
        var dates = new Date[]{null, new Date(1)};
        assertTrue(Comparison.strict_eq(dates, new Date[]{null, new Date(1)}));
        assertTrue(Comparison.strict_ne(dates, new Date[]{null, new Date(2)}));
        assertFalse(Comparison.strict_eq(dates, new Date[]{new Date(1)}));
        assertTrue(Comparison.strict_eq(new Date[][]{dates}, new Date[][]{dates.clone()}));
        assertFalse(Comparison.strict_eq(new String[]{"x"}, new String[]{"x"}));
    }

    @Test
    void testFloatEq() {
        final Float nan = Float.NaN;
        final Float inf_pos = Float.POSITIVE_INFINITY;
        final Float inf_neg = Float.NEGATIVE_INFINITY;
        final Float nil = null;
        final Float pos = 1.1f;
        final Float neg = -pos;

        assertTrue(Comparison.eq(pos, pos));
        assertFalse(Comparison.eq(pos, neg));
        assertFalse(Comparison.eq(neg, pos));
        assertTrue(Comparison.eq(neg, neg));
        assertTrue(Comparison.eq(nan, nan));
        assertFalse(Comparison.eq(pos, nan));
        assertFalse(Comparison.eq(inf_pos, nan));
        assertFalse(Comparison.eq(inf_neg, nan));
        assertFalse(Comparison.eq(nan, pos));
        assertFalse(Comparison.eq(nan, inf_pos));
        assertFalse(Comparison.eq(nan, inf_neg));
        assertTrue(Comparison.eq(inf_pos, inf_pos));
        assertTrue(Comparison.eq(inf_neg, inf_neg));
        assertFalse(Comparison.eq(inf_pos, inf_neg));
        assertFalse(Comparison.eq(inf_neg, inf_pos));
        assertFalse(Comparison.eq(pos, inf_pos));
        assertFalse(Comparison.eq(inf_pos, pos));
        assertFalse(Comparison.eq(pos, inf_neg));
        assertFalse(Comparison.eq(inf_neg, pos));
        assertTrue(Comparison.eq(nil, nil));
        assertFalse(Comparison.eq(pos, nil));
        assertFalse(Comparison.eq(nil, pos));
    }

    @Test
    void testDoubleEq() {
        final Double nan = Double.NaN;
        final Double inf_pos = Double.POSITIVE_INFINITY;
        final Double inf_neg = Double.NEGATIVE_INFINITY;
        final Double nil = null;
        final Double pos = 1.1;
        final Double neg = -pos;

        assertTrue(Comparison.eq(pos, pos));
        assertFalse(Comparison.eq(pos, neg));
        assertFalse(Comparison.eq(neg, pos));
        assertTrue(Comparison.eq(neg, neg));
        assertTrue(Comparison.eq(nan, nan));
        assertFalse(Comparison.eq(pos, nan));
        assertFalse(Comparison.eq(inf_pos, nan));
        assertFalse(Comparison.eq(inf_neg, nan));
        assertFalse(Comparison.eq(nan, pos));
        assertFalse(Comparison.eq(nan, inf_pos));
        assertFalse(Comparison.eq(nan, inf_neg));
        assertTrue(Comparison.eq(inf_pos, inf_pos));
        assertTrue(Comparison.eq(inf_neg, inf_neg));
        assertFalse(Comparison.eq(inf_pos, inf_neg));
        assertFalse(Comparison.eq(inf_neg, inf_pos));
        assertFalse(Comparison.eq(pos, inf_pos));
        assertFalse(Comparison.eq(inf_pos, pos));
        assertFalse(Comparison.eq(pos, inf_neg));
        assertFalse(Comparison.eq(inf_neg, pos));
        assertTrue(Comparison.eq(nil, nil));
        assertFalse(Comparison.eq(pos, nil));
        assertFalse(Comparison.eq(nil, pos));
    }

    /**
     * 1 and the number two steps below it are one rounding of 1 apart, and two roundings of the lower number.
     */
    @Test
    void equalityDoesNotDependOnTheOrderOfTheNumbers() {
        var below = 0.9999999999999998;
        assertTrue(Comparison.eq(1.0, below));
        assertTrue(Comparison.eq(below, 1.0));
        assertFalse(Comparison.ne(below, 1.0));
        assertFalse(Comparison.lt(below, 1.0));
        assertFalse(Comparison.gt(1.0, below));
        assertTrue(Comparison.ge(below, 1.0));
        assertTrue(Comparison.le(1.0, below));
        assertTrue(Comparison.eq(-1.0, -below));
        assertTrue(Comparison.eq(-below, -1.0));
        assertFalse(Comparison.gt(-below, -1.0));
        assertFalse(Comparison.lt(-1.0, -below));

        var belowFloat = Math.nextDown(Math.nextDown(1f));
        assertTrue(Comparison.eq(1f, belowFloat));
        assertTrue(Comparison.eq(belowFloat, 1f));
        assertFalse(Comparison.gt(-belowFloat, -1f));

        // three steps below 1 are more than its rounding
        assertFalse(Comparison.eq(1.0, Math.nextDown(below)));
        assertFalse(Comparison.eq(Math.nextDown(below), 1.0));
        assertTrue(Comparison.lt(Math.nextDown(below), 1.0));
    }

    /**
     * Exactly one of {@code <}, {@code ==} and {@code >} holds for two numbers, and the other operators follow them.
     * The numbers are the neighbours of zero, of powers of two, where the rounding changes, and of the ends of the
     * type.
     */
    @Test
    void doublesCompareOneWay() {
        var bases = new double[]{0, Double.MIN_NORMAL, 0.25, 0.5, 1, 1.5, 2, 4, 1024, 0.1, 1e300, Double.MAX_VALUE,
                Double.POSITIVE_INFINITY};
        for (var base : bases) {
            var values = new double[24];
            var down = base;
            var up = base;
            for (var i = 0; i < 12; i += 2) {
                values[i] = down;
                values[i + 1] = -down;
                values[i + 12] = up;
                values[i + 13] = -up;
                down = Math.nextDown(down);
                up = Math.nextUp(up);
            }
            for (var x : values) {
                for (var y : values) {
                    assertComparesOneWay(x, y, Comparison.eq(x, y), Comparison.gt(x, y), Comparison.lt(x, y));
                    assertEquals(Comparison.eq(x, y), Comparison.eq(y, x), x + " == " + y);
                    assertEquals(!Comparison.eq(x, y), Comparison.ne(x, y), x + " != " + y);
                    assertEquals(Comparison.eq(x, y) || Comparison.gt(x, y), Comparison.ge(x, y), x + " >= " + y);
                    assertEquals(Comparison.eq(x, y) || Comparison.lt(x, y), Comparison.le(x, y), x + " <= " + y);
                    assertEquals(Comparison.gt(x, y), Comparison.lt(y, x), x + " > " + y);
                }
            }
        }
    }

    @Test
    void floatsCompareOneWay() {
        var bases = new float[]{0, Float.MIN_NORMAL, 0.25f, 0.5f, 1, 1.5f, 2, 4, 1024, 0.1f, 1e30f, Float.MAX_VALUE,
                Float.POSITIVE_INFINITY};
        for (var base : bases) {
            var values = new float[24];
            var down = base;
            var up = base;
            for (var i = 0; i < 12; i += 2) {
                values[i] = down;
                values[i + 1] = -down;
                values[i + 12] = up;
                values[i + 13] = -up;
                down = Math.nextDown(down);
                up = Math.nextUp(up);
            }
            for (var x : values) {
                for (var y : values) {
                    assertComparesOneWay(x, y, Comparison.eq(x, y), Comparison.gt(x, y), Comparison.lt(x, y));
                    assertEquals(Comparison.eq(x, y), Comparison.eq(y, x), x + " == " + y);
                    assertEquals(!Comparison.eq(x, y), Comparison.ne(x, y), x + " != " + y);
                    assertEquals(Comparison.eq(x, y) || Comparison.gt(x, y), Comparison.ge(x, y), x + " >= " + y);
                    assertEquals(Comparison.eq(x, y) || Comparison.lt(x, y), Comparison.le(x, y), x + " <= " + y);
                    assertEquals(Comparison.gt(x, y), Comparison.lt(y, x), x + " > " + y);
                }
            }
        }
    }

    private static void assertComparesOneWay(double x, double y, boolean equal, boolean greater, boolean less) {
        var holding = (equal ? 1 : 0) + (greater ? 1 : 0) + (less ? 1 : 0);
        assertEquals(1, holding, x + " and " + y + ": == " + equal + ", > " + greater + ", < " + less);
    }

    @Test
    void testIntegerEq() {
        final Integer inf_pos = Integer.MAX_VALUE;
        final Integer inf_neg = Integer.MIN_VALUE;
        final Integer nil = null;
        final Integer pos = 1;
        final Integer neg = -pos;

        assertTrue(Comparison.eq(pos, pos));
        assertFalse(Comparison.eq(pos, neg));
        assertFalse(Comparison.eq(neg, pos));
        assertTrue(Comparison.eq(neg, neg));
        assertTrue(Comparison.eq(inf_pos, inf_pos));
        assertTrue(Comparison.eq(inf_neg, inf_neg));
        assertFalse(Comparison.eq(inf_pos, inf_neg));
        assertFalse(Comparison.eq(inf_neg, inf_pos));
        assertFalse(Comparison.eq(pos, inf_pos));
        assertFalse(Comparison.eq(inf_pos, pos));
        assertFalse(Comparison.eq(pos, inf_neg));
        assertFalse(Comparison.eq(inf_neg, pos));
        assertTrue(Comparison.eq(nil, nil));
        assertFalse(Comparison.eq(pos, nil));
        assertFalse(Comparison.eq(nil, pos));
    }

    @Test
    void testFloatNe() {
        final Float nan = Float.NaN;
        final Float inf_pos = Float.POSITIVE_INFINITY;
        final Float inf_neg = Float.NEGATIVE_INFINITY;
        final Float nil = null;
        final Float pos = 1.1f;
        final Float neg = -pos;

        assertFalse(Comparison.ne(pos, pos));
        assertTrue(Comparison.ne(pos, neg));
        assertTrue(Comparison.ne(neg, pos));
        assertFalse(Comparison.ne(neg, neg));
        assertFalse(Comparison.ne(nan, nan));
        assertTrue(Comparison.ne(pos, nan));
        assertTrue(Comparison.ne(inf_pos, nan));
        assertTrue(Comparison.ne(inf_neg, nan));
        assertTrue(Comparison.ne(nan, pos));
        assertTrue(Comparison.ne(nan, inf_pos));
        assertTrue(Comparison.ne(nan, inf_neg));
        assertFalse(Comparison.ne(inf_pos, inf_pos));
        assertFalse(Comparison.ne(inf_neg, inf_neg));
        assertTrue(Comparison.ne(inf_pos, inf_neg));
        assertTrue(Comparison.ne(inf_neg, inf_pos));
        assertTrue(Comparison.ne(pos, inf_pos));
        assertTrue(Comparison.ne(inf_pos, pos));
        assertTrue(Comparison.ne(pos, inf_neg));
        assertTrue(Comparison.ne(inf_neg, pos));
        assertFalse(Comparison.ne(nil, nil));
        assertTrue(Comparison.ne(pos, nil));
        assertTrue(Comparison.ne(nil, pos));
    }

    @Test
    void testDoubleNe() {
        final Double nan = Double.NaN;
        final Double inf_pos = Double.POSITIVE_INFINITY;
        final Double inf_neg = Double.NEGATIVE_INFINITY;
        final Double nil = null;
        final Double pos = 1.1;
        final Double neg = -pos;

        assertFalse(Comparison.ne(pos, pos));
        assertTrue(Comparison.ne(pos, neg));
        assertTrue(Comparison.ne(neg, pos));
        assertFalse(Comparison.ne(neg, neg));
        assertFalse(Comparison.ne(nan, nan));
        assertTrue(Comparison.ne(pos, nan));
        assertTrue(Comparison.ne(inf_pos, nan));
        assertTrue(Comparison.ne(inf_neg, nan));
        assertTrue(Comparison.ne(nan, pos));
        assertTrue(Comparison.ne(nan, inf_pos));
        assertTrue(Comparison.ne(nan, inf_neg));
        assertFalse(Comparison.ne(inf_pos, inf_pos));
        assertFalse(Comparison.ne(inf_neg, inf_neg));
        assertTrue(Comparison.ne(inf_pos, inf_neg));
        assertTrue(Comparison.ne(inf_neg, inf_pos));
        assertTrue(Comparison.ne(pos, inf_pos));
        assertTrue(Comparison.ne(inf_pos, pos));
        assertTrue(Comparison.ne(pos, inf_neg));
        assertTrue(Comparison.ne(inf_neg, pos));
        assertFalse(Comparison.ne(nil, nil));
        assertTrue(Comparison.ne(pos, nil));
        assertTrue(Comparison.ne(nil, pos));
    }

    @Test
    void testIntegerNe() {
        final Integer inf_pos = Integer.MAX_VALUE;
        final Integer inf_neg = Integer.MIN_VALUE;
        final Integer nil = null;
        final Integer pos = 1;
        final Integer neg = -pos;

        assertFalse(Comparison.ne(pos, pos));
        assertTrue(Comparison.ne(pos, neg));
        assertTrue(Comparison.ne(neg, pos));
        assertFalse(Comparison.ne(neg, neg));
        assertFalse(Comparison.ne(inf_pos, inf_pos));
        assertFalse(Comparison.ne(inf_neg, inf_neg));
        assertTrue(Comparison.ne(inf_pos, inf_neg));
        assertTrue(Comparison.ne(inf_neg, inf_pos));
        assertTrue(Comparison.ne(pos, inf_pos));
        assertTrue(Comparison.ne(inf_pos, pos));
        assertTrue(Comparison.ne(pos, inf_neg));
        assertTrue(Comparison.ne(inf_neg, pos));
        assertFalse(Comparison.ne(nil, nil));
        assertTrue(Comparison.ne(pos, nil));
        assertTrue(Comparison.ne(nil, pos));
    }

    @Test
    void testFloatGt() {
        final Float nan = Float.NaN;
        final Float inf_pos = Float.POSITIVE_INFINITY;
        final Float inf_neg = Float.NEGATIVE_INFINITY;
        final Float nil = null;
        final Float pos = 1.1f;
        final Float neg = -pos;

        assertFalse(Comparison.gt(pos, pos));
        assertTrue(Comparison.gt(pos, neg));
        assertFalse(Comparison.gt(neg, pos));
        assertFalse(Comparison.gt(neg, neg));
        assertFalse(Comparison.gt(nan, nan));
        assertNull(Comparison.gt(pos, nan));
        assertNull(Comparison.gt(inf_pos, nan));
        assertNull(Comparison.gt(inf_neg, nan));
        assertNull(Comparison.gt(nan, pos));
        assertNull(Comparison.gt(nan, inf_pos));
        assertNull(Comparison.gt(nan, inf_neg));
        assertFalse(Comparison.gt(inf_pos, inf_pos));
        assertFalse(Comparison.gt(inf_neg, inf_neg));
        assertTrue(Comparison.gt(inf_pos, inf_neg));
        assertFalse(Comparison.gt(inf_neg, inf_pos));
        assertFalse(Comparison.gt(pos, inf_pos));
        assertTrue(Comparison.gt(inf_pos, pos));
        assertTrue(Comparison.gt(pos, inf_neg));
        assertFalse(Comparison.gt(inf_neg, pos));
        assertFalse(Comparison.gt(nil, nil));
        assertNull(Comparison.gt(pos, nil));
        assertNull(Comparison.gt(nil, pos));
        // The answer is read from the values, not from the objects holding them.
        assertFalse(Comparison.gt(Float.valueOf(Float.NaN), Float.valueOf(Float.NaN)));
        assertFalse(Comparison.gt(Float.valueOf(1.1f), Float.valueOf(1.1f)));
    }

    @Test
    void testDoubleGt() {
        final Double nan = Double.NaN;
        final Double inf_pos = Double.POSITIVE_INFINITY;
        final Double inf_neg = Double.NEGATIVE_INFINITY;
        final Double nil = null;
        final Double pos = 1.1;
        final Double neg = -pos;

        assertFalse(Comparison.gt(pos, pos));
        assertTrue(Comparison.gt(pos, neg));
        assertFalse(Comparison.gt(neg, pos));
        assertFalse(Comparison.gt(neg, neg));
        assertFalse(Comparison.gt(nan, nan));
        assertNull(Comparison.gt(pos, nan));
        assertNull(Comparison.gt(inf_pos, nan));
        assertNull(Comparison.gt(inf_neg, nan));
        assertNull(Comparison.gt(nan, pos));
        assertNull(Comparison.gt(nan, inf_pos));
        assertNull(Comparison.gt(nan, inf_neg));
        assertFalse(Comparison.gt(inf_pos, inf_pos));
        assertFalse(Comparison.gt(inf_neg, inf_neg));
        assertTrue(Comparison.gt(inf_pos, inf_neg));
        assertFalse(Comparison.gt(inf_neg, inf_pos));
        assertFalse(Comparison.gt(pos, inf_pos));
        assertTrue(Comparison.gt(inf_pos, pos));
        assertTrue(Comparison.gt(pos, inf_neg));
        assertFalse(Comparison.gt(inf_neg, pos));
        assertFalse(Comparison.gt(nil, nil));
        assertNull(Comparison.gt(pos, nil));
        assertNull(Comparison.gt(nil, pos));
        // The answer is read from the values, not from the objects holding them.
        assertFalse(Comparison.gt(Double.valueOf(Double.NaN), Double.valueOf(Double.NaN)));
        assertFalse(Comparison.gt(Double.valueOf(1.1), Double.valueOf(1.1)));
    }

    @Test
    void testIntegerGt() {
        final Integer inf_pos = Integer.MAX_VALUE;
        final Integer inf_neg = Integer.MIN_VALUE;
        final Integer nil = null;
        final Integer pos = 1;
        final Integer neg = -pos;

        assertFalse(Comparison.gt(pos, pos));
        assertTrue(Comparison.gt(pos, neg));
        assertFalse(Comparison.gt(neg, pos));
        assertFalse(Comparison.gt(neg, neg));
        assertFalse(Comparison.gt(inf_pos, inf_pos));
        assertFalse(Comparison.gt(inf_neg, inf_neg));
        assertTrue(Comparison.gt(inf_pos, inf_neg));
        assertFalse(Comparison.gt(inf_neg, inf_pos));
        assertFalse(Comparison.gt(pos, inf_pos));
        assertTrue(Comparison.gt(inf_pos, pos));
        assertTrue(Comparison.gt(pos, inf_neg));
        assertFalse(Comparison.gt(inf_neg, pos));
        assertFalse(Comparison.gt(nil, nil));
        assertNull(Comparison.gt(pos, nil));
        assertNull(Comparison.gt(nil, pos));
    }

    @Test
    void testFloatLt() {
        final Float nan = Float.NaN;
        final Float inf_pos = Float.POSITIVE_INFINITY;
        final Float inf_neg = Float.NEGATIVE_INFINITY;
        final Float nil = null;
        final Float pos = 1.1f;
        final Float neg = -pos;

        assertFalse(Comparison.lt(pos, pos));
        assertFalse(Comparison.lt(pos, neg));
        assertTrue(Comparison.lt(neg, pos));
        assertFalse(Comparison.lt(neg, neg));
        assertFalse(Comparison.lt(nan, nan));
        assertNull(Comparison.lt(pos, nan));
        assertNull(Comparison.lt(inf_pos, nan));
        assertNull(Comparison.lt(inf_neg, nan));
        assertNull(Comparison.lt(nan, pos));
        assertNull(Comparison.lt(nan, inf_pos));
        assertNull(Comparison.lt(nan, inf_neg));
        assertFalse(Comparison.lt(inf_pos, inf_pos));
        assertFalse(Comparison.lt(inf_neg, inf_neg));
        assertFalse(Comparison.lt(inf_pos, inf_neg));
        assertTrue(Comparison.lt(inf_neg, inf_pos));
        assertTrue(Comparison.lt(pos, inf_pos));
        assertFalse(Comparison.lt(inf_pos, pos));
        assertFalse(Comparison.lt(pos, inf_neg));
        assertTrue(Comparison.lt(inf_neg, pos));
        assertFalse(Comparison.lt(nil, nil));
        assertNull(Comparison.lt(pos, nil));
        assertNull(Comparison.lt(nil, pos));
    }

    @Test
    void testDoubleLt() {
        final Double nan = Double.NaN;
        final Double inf_pos = Double.POSITIVE_INFINITY;
        final Double inf_neg = Double.NEGATIVE_INFINITY;
        final Double nil = null;
        final Double pos = 1.1;
        final Double neg = -pos;

        assertFalse(Comparison.lt(pos, pos));
        assertFalse(Comparison.lt(pos, neg));
        assertTrue(Comparison.lt(neg, pos));
        assertFalse(Comparison.lt(neg, neg));
        assertFalse(Comparison.lt(nan, nan));
        assertNull(Comparison.lt(pos, nan));
        assertNull(Comparison.lt(inf_pos, nan));
        assertNull(Comparison.lt(inf_neg, nan));
        assertNull(Comparison.lt(nan, pos));
        assertNull(Comparison.lt(nan, inf_pos));
        assertNull(Comparison.lt(nan, inf_neg));
        assertFalse(Comparison.lt(inf_pos, inf_pos));
        assertFalse(Comparison.lt(inf_neg, inf_neg));
        assertFalse(Comparison.lt(inf_pos, inf_neg));
        assertTrue(Comparison.lt(inf_neg, inf_pos));
        assertTrue(Comparison.lt(pos, inf_pos));
        assertFalse(Comparison.lt(inf_pos, pos));
        assertFalse(Comparison.lt(pos, inf_neg));
        assertTrue(Comparison.lt(inf_neg, pos));
        assertFalse(Comparison.lt(nil, nil));
        assertNull(Comparison.lt(pos, nil));
        assertNull(Comparison.lt(nil, pos));
    }

    @Test
    void testIntegerLt() {
        final Integer inf_pos = Integer.MAX_VALUE;
        final Integer inf_neg = Integer.MIN_VALUE;
        final Integer nil = null;
        final Integer pos = 1;
        final Integer neg = -pos;

        assertFalse(Comparison.lt(pos, pos));
        assertFalse(Comparison.lt(pos, neg));
        assertTrue(Comparison.lt(neg, pos));
        assertFalse(Comparison.lt(neg, neg));
        assertFalse(Comparison.lt(inf_pos, inf_pos));
        assertFalse(Comparison.lt(inf_neg, inf_neg));
        assertFalse(Comparison.lt(inf_pos, inf_neg));
        assertTrue(Comparison.lt(inf_neg, inf_pos));
        assertTrue(Comparison.lt(pos, inf_pos));
        assertFalse(Comparison.lt(inf_pos, pos));
        assertFalse(Comparison.lt(pos, inf_neg));
        assertTrue(Comparison.lt(inf_neg, pos));
        assertFalse(Comparison.lt(nil, nil));
        assertNull(Comparison.lt(pos, nil));
        assertNull(Comparison.lt(nil, pos));
    }

    @Test
    void testFloatGe() {
        final Float nan = Float.NaN;
        final Float inf_pos = Float.POSITIVE_INFINITY;
        final Float inf_neg = Float.NEGATIVE_INFINITY;
        final Float nil = null;
        final Float pos = 1.1f;
        final Float neg = -pos;

        assertTrue(Comparison.ge(pos, pos));
        assertTrue(Comparison.ge(pos, neg));
        assertFalse(Comparison.ge(neg, pos));
        assertTrue(Comparison.ge(neg, neg));
        assertTrue(Comparison.ge(nan, nan));
        assertNull(Comparison.ge(pos, nan));
        assertNull(Comparison.ge(inf_pos, nan));
        assertNull(Comparison.ge(inf_neg, nan));
        assertNull(Comparison.ge(nan, pos));
        assertNull(Comparison.ge(nan, inf_pos));
        assertNull(Comparison.ge(nan, inf_neg));
        assertTrue(Comparison.ge(inf_pos, inf_pos));
        assertTrue(Comparison.ge(inf_neg, inf_neg));
        assertTrue(Comparison.ge(inf_pos, inf_neg));
        assertFalse(Comparison.ge(inf_neg, inf_pos));
        assertFalse(Comparison.ge(pos, inf_pos));
        assertTrue(Comparison.ge(inf_pos, pos));
        assertTrue(Comparison.ge(pos, inf_neg));
        assertFalse(Comparison.ge(inf_neg, pos));
        assertTrue(Comparison.ge(nil, nil));
        assertNull(Comparison.ge(pos, nil));
        assertNull(Comparison.ge(nil, pos));
    }

    @Test
    void testDoubleGe() {
        final Double nan = Double.NaN;
        final Double inf_pos = Double.POSITIVE_INFINITY;
        final Double inf_neg = Double.NEGATIVE_INFINITY;
        final Double nil = null;
        final Double pos = 1.1;
        final Double neg = -pos;

        assertTrue(Comparison.ge(pos, pos));
        assertTrue(Comparison.ge(pos, neg));
        assertFalse(Comparison.ge(neg, pos));
        assertTrue(Comparison.ge(neg, neg));
        assertTrue(Comparison.ge(nan, nan));
        assertNull(Comparison.ge(pos, nan));
        assertNull(Comparison.ge(inf_pos, nan));
        assertNull(Comparison.ge(inf_neg, nan));
        assertNull(Comparison.ge(nan, pos));
        assertNull(Comparison.ge(nan, inf_pos));
        assertNull(Comparison.ge(nan, inf_neg));
        assertTrue(Comparison.ge(inf_pos, inf_pos));
        assertTrue(Comparison.ge(inf_neg, inf_neg));
        assertTrue(Comparison.ge(inf_pos, inf_neg));
        assertFalse(Comparison.ge(inf_neg, inf_pos));
        assertFalse(Comparison.ge(pos, inf_pos));
        assertTrue(Comparison.ge(inf_pos, pos));
        assertTrue(Comparison.ge(pos, inf_neg));
        assertFalse(Comparison.ge(inf_neg, pos));
        assertTrue(Comparison.ge(nil, nil));
        assertNull(Comparison.ge(pos, nil));
        assertNull(Comparison.ge(nil, pos));
    }

    @Test
    void testIntegerGe() {
        final Integer inf_pos = Integer.MAX_VALUE;
        final Integer inf_neg = Integer.MIN_VALUE;
        final Integer nil = null;
        final Integer pos = 1;
        final Integer neg = -pos;

        assertTrue(Comparison.ge(pos, pos));
        assertTrue(Comparison.ge(pos, neg));
        assertFalse(Comparison.ge(neg, pos));
        assertTrue(Comparison.ge(neg, neg));
        assertTrue(Comparison.ge(inf_pos, inf_pos));
        assertTrue(Comparison.ge(inf_neg, inf_neg));
        assertTrue(Comparison.ge(inf_pos, inf_neg));
        assertFalse(Comparison.ge(inf_neg, inf_pos));
        assertFalse(Comparison.ge(pos, inf_pos));
        assertTrue(Comparison.ge(inf_pos, pos));
        assertTrue(Comparison.ge(pos, inf_neg));
        assertFalse(Comparison.ge(inf_neg, pos));
        assertTrue(Comparison.ge(nil, nil));
        assertNull(Comparison.ge(pos, nil));
        assertNull(Comparison.ge(nil, pos));
    }

    @Test
    void testFloatLe() {
        final Float nan = Float.NaN;
        final Float inf_pos = Float.POSITIVE_INFINITY;
        final Float inf_neg = Float.NEGATIVE_INFINITY;
        final Float nil = null;
        final Float pos = 1.1f;
        final Float neg = -pos;

        assertTrue(Comparison.le(pos, pos));
        assertFalse(Comparison.le(pos, neg));
        assertTrue(Comparison.le(neg, pos));
        assertTrue(Comparison.le(neg, neg));
        assertTrue(Comparison.le(nan, nan));
        assertNull(Comparison.le(pos, nan));
        assertNull(Comparison.le(inf_pos, nan));
        assertNull(Comparison.le(inf_neg, nan));
        assertNull(Comparison.le(nan, pos));
        assertNull(Comparison.le(nan, inf_pos));
        assertNull(Comparison.le(nan, inf_neg));
        assertTrue(Comparison.le(inf_pos, inf_pos));
        assertTrue(Comparison.le(inf_neg, inf_neg));
        assertFalse(Comparison.le(inf_pos, inf_neg));
        assertTrue(Comparison.le(inf_neg, inf_pos));
        assertTrue(Comparison.le(pos, inf_pos));
        assertFalse(Comparison.le(inf_pos, pos));
        assertFalse(Comparison.le(pos, inf_neg));
        assertTrue(Comparison.le(inf_neg, pos));
        assertTrue(Comparison.le(nil, nil));
        assertNull(Comparison.le(pos, nil));
        assertNull(Comparison.le(nil, pos));
    }

    @Test
    void testDoubleLe() {
        final Double nan = Double.NaN;
        final Double inf_pos = Double.POSITIVE_INFINITY;
        final Double inf_neg = Double.NEGATIVE_INFINITY;
        final Double nil = null;
        final Double pos = 1.1;
        final Double neg = -pos;

        assertTrue(Comparison.le(pos, pos));
        assertFalse(Comparison.le(pos, neg));
        assertTrue(Comparison.le(neg, pos));
        assertTrue(Comparison.le(neg, neg));
        assertTrue(Comparison.le(nan, nan));
        assertNull(Comparison.le(pos, nan));
        assertNull(Comparison.le(inf_pos, nan));
        assertNull(Comparison.le(inf_neg, nan));
        assertNull(Comparison.le(nan, pos));
        assertNull(Comparison.le(nan, inf_pos));
        assertNull(Comparison.le(nan, inf_neg));
        assertTrue(Comparison.le(inf_pos, inf_pos));
        assertTrue(Comparison.le(inf_neg, inf_neg));
        assertFalse(Comparison.le(inf_pos, inf_neg));
        assertTrue(Comparison.le(inf_neg, inf_pos));
        assertTrue(Comparison.le(pos, inf_pos));
        assertFalse(Comparison.le(inf_pos, pos));
        assertFalse(Comparison.le(pos, inf_neg));
        assertTrue(Comparison.le(inf_neg, pos));
        assertTrue(Comparison.le(nil, nil));
        assertNull(Comparison.le(pos, nil));
        assertNull(Comparison.le(nil, pos));
    }

    @Test
    void testIntegerLe() {
        final Integer inf_pos = Integer.MAX_VALUE;
        final Integer inf_neg = Integer.MIN_VALUE;
        final Integer nil = null;
        final Integer pos = 1;
        final Integer neg = -pos;

        assertTrue(Comparison.le(pos, pos));
        assertFalse(Comparison.le(pos, neg));
        assertTrue(Comparison.le(neg, pos));
        assertTrue(Comparison.le(neg, neg));
        assertTrue(Comparison.le(inf_pos, inf_pos));
        assertTrue(Comparison.le(inf_neg, inf_neg));
        assertFalse(Comparison.le(inf_pos, inf_neg));
        assertTrue(Comparison.le(inf_neg, inf_pos));
        assertTrue(Comparison.le(pos, inf_pos));
        assertFalse(Comparison.le(inf_pos, pos));
        assertFalse(Comparison.le(pos, inf_neg));
        assertTrue(Comparison.le(inf_neg, pos));
        assertTrue(Comparison.le(nil, nil));
        assertNull(Comparison.le(pos, nil));
        assertNull(Comparison.le(nil, pos));
    }

    @Test
    void testBigDecimalEq() {
        final BigDecimal infPos = BigDecimal.valueOf(Long.MAX_VALUE);
        final BigDecimal infNeg = BigDecimal.valueOf(Long.MIN_VALUE);
        final BigDecimal nil = null;
        final BigDecimal pos = BigDecimal.ONE;
        final BigDecimal neg = pos.negate();

        assertTrue(Comparison.eq(pos, pos));
        assertFalse(Comparison.eq(pos, neg));
        assertFalse(Comparison.eq(neg, pos));
        assertTrue(Comparison.eq(neg, neg));
        assertTrue(Comparison.eq(infPos, infPos));
        assertTrue(Comparison.eq(infNeg, infNeg));
        assertFalse(Comparison.eq(infPos, infNeg));
        assertFalse(Comparison.eq(infNeg, infPos));
        assertFalse(Comparison.eq(pos, infPos));
        assertFalse(Comparison.eq(infPos, pos));
        assertFalse(Comparison.eq(pos, infNeg));
        assertFalse(Comparison.eq(infNeg, pos));
        assertTrue(Comparison.eq(nil, nil));
        assertFalse(Comparison.eq(pos, nil));
        assertFalse(Comparison.eq(nil, pos));
    }

    @ParameterizedTest(name = "eq({0}, {1}) = {2}")
    @CsvSource({
            "0.00000050, 0.0000005, true",
            "0.0000005, 0.00000050, true",
            "-0.00000050, -0.0000005, true",
            "-0.0000005, -0.00000050, true",

            "0.0000005, 0.00000049, true",
            "0.00000049, 0.0000005, true",
            "-0.0000005, -0.00000049, true",
            "-0.00000049, -0.0000005, true",

            "0.00000050, 0.00000049, false",
            "0.00000049, 0.00000050, false",
            "-0.00000050, -0.00000049, false",
            "-0.00000049, -0.00000050, false",

            "0.00000050, 0, false",
            "0, 0.00000050, false",
            "-0.00000050, 0, false",
            "0, -0.00000050, false",

            "0.0000005, 0, false",
            "0, 0.0000005, false",
            "-0.0000005, 0, false",
            "0, -0.0000005, false",

            "0.00000049, 0, true",
            "0, 0.00000049, true",
            "-0.00000049, 0, true",
            "0, -0.00000049, true",

            "0.000005, 0.0000049, true",
            "0.0000049, 0.000005, true",

            "0.00005, 0.000049, false",
            "0.000049, 0.00005, false"})
    void testBigDecimalEqUlp(BigDecimal x, BigDecimal y, boolean expected) {
        assertEquals(expected, Comparison.eq(x, y));
    }

    @Test
    void testStringEq() {
        assertTrue(Comparison.string_eq("aaa111aaa", "aaa111aaa"));
        assertTrue(Comparison.string_eq("11", "11"));
        assertTrue(Comparison.string_eq(null, null));
        assertFalse(Comparison.string_eq(null, "some"));
        assertFalse(Comparison.string_eq("some", null));
        assertFalse(Comparison.string_eq("aaa111aaa", "aaa222aaa"));
    }

    @Test
    void testStringNe() {
        assertFalse(Comparison.string_ne("aaa111aaa", "aaa111aaa"));
        assertFalse(Comparison.string_ne("11", "11"));
        assertFalse(Comparison.string_ne(null, null));
        assertTrue(Comparison.string_ne(null, "some"));
        assertTrue(Comparison.string_ne("some", null));
        assertTrue(Comparison.string_ne("aaa111aaa", "aaa222aaa"));
    }

    @Test
    void testStringLt() {
        assertFalse(Comparison.string_lt("aaa111aaa", "aaa111aaa"));
        assertFalse(Comparison.string_lt("11", "11"));
        assertFalse(Comparison.string_lt(null, null));
        assertTrue(Comparison.string_lt(null, "some"));
        assertFalse(Comparison.string_lt("some", null));
        assertTrue(Comparison.string_lt("aaa111aaa", "aaa222aaa"));
        assertTrue(Comparison.string_lt("a", "b"));
        assertTrue(Comparison.string_lt("a11b3", "a11b22"));
    }

    @Test
    void testStringLe() {
        assertTrue(Comparison.string_le("aaa111aaa", "aaa111aaa"));
        assertTrue(Comparison.string_le("11", "11"));
        assertTrue(Comparison.string_le(null, null));
        assertTrue(Comparison.string_le(null, "some"));
        assertFalse(Comparison.string_le("some", null));
        assertTrue(Comparison.string_le("aaa111aaa", "aaa222aaa"));
        assertTrue(Comparison.string_le("a", "b"));
        assertTrue(Comparison.string_le("a11b3", "a11b22"));
    }

    @Test
    void testStringGt() {
        assertFalse(Comparison.string_gt("aaa111aaa", "aaa111aaa"));
        assertFalse(Comparison.string_gt("11", "11"));
        assertFalse(Comparison.string_gt(null, null));
        assertFalse(Comparison.string_gt(null, "some"));
        assertTrue(Comparison.string_gt("aaa222aaa", "aaa111aaa"));
        assertTrue(Comparison.string_gt("b", "a"));
        assertTrue(Comparison.string_gt("a11b22", "a11b3"));
    }

    @Test
    void testStringGe() {
        assertTrue(Comparison.string_ge("aaa111aaa", "aaa111aaa"));
        assertTrue(Comparison.string_ge("11", "11"));
        assertTrue(Comparison.string_ge(null, null));
        assertTrue(Comparison.string_ge("some", null));
        assertFalse(Comparison.string_ge(null, "some"));
        assertTrue(Comparison.string_ge("aaa222aaa", "aaa111aaa"));
        assertTrue(Comparison.string_ge("b", "a"));
        assertTrue(Comparison.string_ge("a11b22", "a11b3"));
    }

    @Test
    void testCharSequenceEq() {
        assertTrue(Comparison.string_eq("aaa111aaa", (CharSequence) "aaa111aaa"));
        assertTrue(Comparison.string_eq("11", (CharSequence) "11"));
        assertTrue(Comparison.string_eq(null, (CharSequence) null));
        assertFalse(Comparison.string_eq((CharSequence) null, "some"));
        assertFalse(Comparison.string_eq("some", (CharSequence) null));
        assertFalse(Comparison.string_eq("aaa111aaa", (CharSequence) "aaa222aaa"));
    }

    @Test
    void testCharSequenceNe() {
        assertFalse(Comparison.string_ne("aaa111aaa", (CharSequence) "aaa111aaa"));
        assertFalse(Comparison.string_ne("11", (CharSequence) "11"));
        assertFalse(Comparison.string_ne(null, (CharSequence) null));
        assertTrue(Comparison.string_ne((CharSequence) null, "some"));
        assertTrue(Comparison.string_ne("some", (CharSequence) null));
        assertTrue(Comparison.string_ne("aaa111aaa", (CharSequence) "aaa222aaa"));
    }

    @Test
    void testCharSequenceLt() {
        assertFalse(Comparison.string_lt("aaa111aaa", (CharSequence) "aaa111aaa"));
        assertFalse(Comparison.string_lt("11", (CharSequence) "11"));
        assertFalse(Comparison.string_lt(null, (CharSequence) null));
        assertTrue(Comparison.string_lt((CharSequence) null, "some"));
        assertFalse(Comparison.string_lt("some", (CharSequence) null));
        assertTrue(Comparison.string_lt("aaa111aaa", (CharSequence) "aaa222aaa"));
        assertTrue(Comparison.string_lt("a", (CharSequence) "b"));
        assertTrue(Comparison.string_lt("a11b3", (CharSequence) "a11b22"));
    }

    @Test
    void testCharSequenceLe() {
        assertTrue(Comparison.string_le("aaa111aaa", (CharSequence) "aaa111aaa"));
        assertTrue(Comparison.string_le("11", (CharSequence) "11"));
        assertTrue(Comparison.string_le(null, (CharSequence) null));
        assertTrue(Comparison.string_le((CharSequence) null, "some"));
        assertFalse(Comparison.string_le("some", (CharSequence) null));
        assertTrue(Comparison.string_le("aaa111aaa", (CharSequence) "aaa222aaa"));
        assertTrue(Comparison.string_le("a", (CharSequence) "b"));
        assertTrue(Comparison.string_le("a11b3", (CharSequence) "a11b22"));
    }

    @Test
    void testCharSequenceGt() {
        assertFalse(Comparison.string_gt("aaa111aaa", (CharSequence) "aaa111aaa"));
        assertFalse(Comparison.string_gt("11", (CharSequence) "11"));
        assertFalse(Comparison.string_gt(null, (CharSequence) null));
        assertFalse(Comparison.string_gt((CharSequence) null, "some"));
        assertTrue(Comparison.string_gt("aaa222aaa", (CharSequence) "aaa111aaa"));
        assertTrue(Comparison.string_gt("b", (CharSequence) "a"));
        assertTrue(Comparison.string_gt("a11b22", (CharSequence) "a11b3"));
    }

    @Test
    void testCharSequenceGe() {
        assertTrue(Comparison.string_ge("aaa111aaa", (CharSequence) "aaa111aaa"));
        assertTrue(Comparison.string_ge("11", (CharSequence) "11"));
        assertTrue(Comparison.string_ge(null, (CharSequence) null));
        assertTrue(Comparison.string_ge("some", (CharSequence) null));
        assertFalse(Comparison.string_ge((CharSequence) null, "some"));
        assertTrue(Comparison.string_ge("aaa222aaa", (CharSequence) "aaa111aaa"));
        assertTrue(Comparison.string_ge("b", (CharSequence) "a"));
        assertTrue(Comparison.string_ge("a11b22", (CharSequence) "a11b3"));
    }

}
