package org.openl.rules.dt.type;

import org.openl.rules.helpers.DoubleRange;
import org.openl.rules.helpers.IntRange;

/**
 * Reads the bounds of a range of whole numbers for a decimal input.
 *
 * <p>The bounds are the ones of the range of decimal numbers the range is cast to, so an index finds the rules the
 * condition finds: an open bound stays open, and a side without a bound takes the infinity in.
 */
public final class DoubleRangeForIntRangeAdaptor implements IRangeAdaptor<IntRange, Double> {
    private static final DoubleRangeForIntRangeAdaptor INSTANCE = new DoubleRangeForIntRangeAdaptor();

    private DoubleRangeForIntRangeAdaptor() {
    }

    public static IRangeAdaptor<IntRange, Double> getInstance() {
        return INSTANCE;
    }

    @Override
    public Double getMax(IntRange range) {
        return range == null ? null : DoubleRangeAdaptor.getInstance().getMax(DoubleRange.autocast(range, null));
    }

    @Override
    public Double getMin(IntRange range) {
        return range == null ? null : DoubleRangeAdaptor.getInstance().getMin(DoubleRange.autocast(range, null));
    }

    @Override
    public Double adaptValueType(Object value) {
        if (value == null) {
            return null;
        }
        return ((Number) value).doubleValue();
    }
}
