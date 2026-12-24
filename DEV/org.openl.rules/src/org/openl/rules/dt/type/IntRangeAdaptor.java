package org.openl.rules.dt.type;

import java.math.BigInteger;

import org.openl.rules.helpers.IntRange;
import org.openl.rules.range.Range;

public final class IntRangeAdaptor implements IRangeAdaptor<IntRange, Long> {
    private static final IntRangeAdaptor INSTANCE = new IntRangeAdaptor();
    private static final BigInteger LONG_MIN = BigInteger.valueOf(Long.MIN_VALUE);
    private static final BigInteger LONG_MAX = BigInteger.valueOf(Long.MAX_VALUE);

    private IntRangeAdaptor() {
    }

    public static IRangeAdaptor<IntRange, Long> getInstance() {
        return INSTANCE;
    }

    /**
     * Returns the first number above the range, or {@code null} when the range holds the largest {@code long}: no
     * number of the type is above such a range.
     */
    @Override
    public Long getMax(IntRange range) {
        if (range == null) {
            return null;
        }

        long max = range.getMax();
        var right = range.getType().right;
        if (right == Range.Bound.OPEN) {
            return max;
        }
        return right == Range.Bound.UNBOUND || max == Long.MAX_VALUE ? null : Long.valueOf(max + 1);
    }

    /**
     * Returns the first number of the range, or {@code null} when the range starts above the largest {@code long}:
     * no number of the type is in such a range, see {@link #isAboveAllValues(IntRange)}.
     */
    @Override
    public Long getMin(IntRange range) {
        if (range == null || isAboveAllValues(range)) {
            return null;
        }

        long min = range.getMin();
        if (range.getType().left == Range.Bound.OPEN) {
            min++;
        }
        return min;
    }

    @Override
    public boolean isAboveAllValues(IntRange range) {
        return range != null && range.getType().left == Range.Bound.OPEN && range.getMin() == Long.MAX_VALUE;
    }

    @Override
    public boolean isUnboundedWithoutMax() {
        return true;
    }

    /**
     * Gives the number as a {@code long}. A whole number beyond the range of a {@code long} gives the nearest
     * {@code long}, so it is found in the ranges that have no bound on its side.
     */
    @Override
    public Long adaptValueType(Object value) {
        return switch (value) {
            case null -> null;
            case BigInteger number -> number.max(LONG_MIN).min(LONG_MAX).longValue();
            default -> ((Number) value).longValue();
        };
    }
}
