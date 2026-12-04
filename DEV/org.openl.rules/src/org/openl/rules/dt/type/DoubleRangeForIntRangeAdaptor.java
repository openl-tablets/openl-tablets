package org.openl.rules.dt.type;

import org.openl.rules.helpers.IntRange;

public final class DoubleRangeForIntRangeAdaptor implements IRangeAdaptor<IntRange, Double> {
    private static final DoubleRangeForIntRangeAdaptor INSTANCE = new DoubleRangeForIntRangeAdaptor();

    private DoubleRangeForIntRangeAdaptor() {
    }

    public static IRangeAdaptor<IntRange, Double> getInstance() {
        return INSTANCE;
    }

    // The widening to floating point is intended; an explicit cast here is reported as redundant (java:S1905).
    @SuppressWarnings("java:S9395")
    @Override
    public Double getMax(IntRange range) {
        if (range == null) {
            return null;
        }

        double max = range.getMax();
        // the max moves to the right, so that the upper bound of the range gets into the interval
        return max + Math.ulp(max);
    }

    @Override
    public Double getMin(IntRange range) {
        if (range == null) {
            return null;
        }
        return (double) range.getMin();
    }

    @Override
    public Double adaptValueType(Object value) {
        if (value == null) {
            return null;
        }
        return ((Number) value).doubleValue();
    }

    @Override
    public boolean useOriginalSource() {
        return false;
    }

}
