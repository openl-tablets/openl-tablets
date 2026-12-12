package org.openl.rules.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import static org.openl.rules.util.Avg.avg;
import static org.openl.rules.util.Statistics.max;
import static org.openl.rules.util.Statistics.min;
import static org.openl.rules.util.Sum.sum;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;

import org.junit.jupiter.api.Test;

class StatisticsTest {

    @Test
    void testMax() {
        assertNull(max());
        assertNull(max((Integer[]) null));
        assertNull(max(new Integer[0]));
        assertNull(max(new Integer[]{null}));

        assertEquals(Integer.valueOf(10), max(1, 10, 9));
        assertEquals(Double.valueOf(9.5), max(9.5));
        assertEquals(Integer.valueOf(8), max(8, null, 2));
        assertEquals(Double.valueOf(7.0), max(-10.0, 6.0, 7.0));
    }

    @Test
    void testMin() {
        assertNull(min());
        assertNull(min((Integer[]) null));
        assertNull(min(new Integer[0]));
        assertNull(min(new Integer[]{null}));

        assertEquals(Integer.valueOf(1), min(1, 10, 9));
        assertEquals(Double.valueOf(9.5), min(9.5));
        assertEquals(Integer.valueOf(2), min(8, null, 2));
        assertEquals(Double.valueOf(-10.0), min(-10.0, 6.0, 7.0));
    }

    @Test
    void testNaN() {
        var nan = Double.NaN;
        assertEquals(nan, max(1.5, nan));
        assertEquals(nan, max(nan, 1.5));
        assertEquals(nan, max(3.0, nan, 1.0));
        assertEquals(nan, max(Double.POSITIVE_INFINITY, nan));
        assertEquals(nan, min(nan, 1.5));
        assertEquals(nan, min(1.5, nan));
        assertEquals(nan, min(3.0, nan, 1.0));
        assertEquals(nan, min(Double.NEGATIVE_INFINITY, nan));
        assertEquals(nan, min(null, nan, -1.0));
        assertEquals(nan, min(nan, nan));

        assertEquals(Float.NaN, max(1.5f, Float.NaN));
        assertEquals(Float.NaN, min(Float.NaN, 1.5f));
        assertEquals(Float.NaN, min(1.5f, Float.NaN, -1f));
    }

    @Test
    void testSum() {
        assertNull(sum((Integer[]) null));
        assertNull(sum(new Integer[0]));
        assertNull(sum(new Integer[]{null}));

        assertEquals(Integer.valueOf(20), sum(1, 10, 9));
        assertEquals(Double.valueOf(9.5), sum(9.5));
        assertEquals(Integer.valueOf(10), sum(8, null, 2));
        assertEquals(Double.valueOf(3.0), sum(-10.0, 6.0, 7.0));

        assertEquals(Integer.valueOf(15), sum((byte) 3, (byte) 4, (byte) 8));
        assertEquals(Integer.valueOf(15), sum((short) 3, (short) 4, (short) 8));
        assertEquals(Integer.valueOf(15), sum(3, 4, 8));
        assertEquals(Long.valueOf(15), sum(3L, 4L, 8L));
        assertEquals(Float.valueOf(15), sum(3f, 4f, 8f));
        assertEquals(Double.valueOf(15), sum(3d, 4d, 8d));
        assertEquals(Double.valueOf(15), sum((byte) 3, (short) 4, 8));
        assertEquals(BigInteger.valueOf(15), sum(BigInteger.valueOf(3), BigInteger.valueOf(4), BigInteger.valueOf(8)));
        assertEquals(BigDecimal.valueOf(15), sum(BigDecimal.valueOf(3), BigDecimal.valueOf(4), BigDecimal.valueOf(8)));
    }

    @Test
    void testAvg() {
        assertNull(avg((Integer[]) null));
        assertNull(avg(new Integer[0]));
        assertNull(avg(new Integer[]{null}));

        assertEquals(Double.valueOf(20.0 / 3.0), avg(1, 10, 9));
        assertEquals(Double.valueOf(9.5), avg(9.5));
        assertEquals(Double.valueOf(5), avg(8, null, 2));
        assertEquals(Double.valueOf(1), avg(-10.0, 6.0, 7.0));

        assertEquals(Double.valueOf(5), avg((byte) 3, (byte) 4, (byte) 8));
        assertEquals(Double.valueOf(5), avg((short) 3, (short) 4, (short) 8));
        assertEquals(Double.valueOf(5), avg(3, 4, 8));
        assertEquals(Double.valueOf(5), avg(3L, 4L, 8L));
        assertEquals(Float.valueOf(5), avg(3f, 4f, 8f));
        assertEquals(Double.valueOf(5), avg(3d, 4d, 8d));
        assertEquals(Double.valueOf(5), avg((byte) 3, (short) 4, 8));
        assertEquals(BigDecimal.valueOf(5), avg(BigInteger.valueOf(3), BigInteger.valueOf(4), BigInteger.valueOf(8)));
        assertEquals(BigDecimal.valueOf(3.5), avg(BigDecimal.valueOf(3), BigDecimal.valueOf(4)));
        assertEquals(new BigDecimal("5.333333333333333333333333333333333", MathContext.DECIMAL128), avg(BigInteger.valueOf(3), BigInteger.valueOf(5), BigInteger.valueOf(8)));
    }

    /** A sum of whole numbers starts from its first value and skips the missing ones. */
    @Test
    void sumsAndProductsOfWholeNumbersSkipMissingValues() {
        assertEquals(Integer.valueOf(6), sum(new Integer[]{null, 1, 2, null, 3}));
        assertEquals(Long.valueOf(6), sum(new Long[]{1L, null, 5L}));
        assertEquals(Integer.valueOf(300), sum(new Short[]{(short) 100, (short) 200}));
        assertEquals(Integer.valueOf(254), sum(new Byte[]{(byte) 127, (byte) 127}));
        assertEquals(Integer.valueOf(Integer.MIN_VALUE), sum(new Integer[]{Integer.MAX_VALUE, 1}));
        assertEquals(Float.valueOf(-0.0f), sum(new Float[]{null, -0.0f}));
        assertEquals(Long.valueOf(-24), Product.product(new Long[]{null, -4L, 6L}));
        assertNull(sum(new Integer[]{null, null}));
        assertNull(sum(new Long[0]));
        assertNull(sum((Short[]) null));
        assertNull(Product.product(new Long[]{null}));
    }
}
