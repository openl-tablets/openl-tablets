package org.openl.rules.dt.type;

/**
 * @author snshor
 */
public interface IRangeAdaptor<T, C extends Comparable<?>> {

    /**
     * Gets max value of range.
     *
     * @return the max bound of the expression min <= X && X < max. Returns null for a bound past the largest value
     *         of the type, which every value is below.
     */
    C getMax(T param);

    /**
     * Gets min value of range.
     *
     * @return the min bound of the expression min <= X && X < max. Returns null for a range without a lower bound,
     *         and for a bound past the largest value of the type, see {@link #isAboveAllValues(Object)}.
     */
    C getMin(T param);

    /**
     * Adapts value type to the type of specific <code>IRangeAdaptor</code> implementation. To have the possibility to
     * compare these values.
     *
     * @param value that is going to be compared with values returned by {@link #getMax(Object)} and
     *              {@link #getMin(Object)} values.
     * @return value, casted to the type of specific <code>IRangeAdaptor</code> implementation.
     */
    C adaptValueType(Object value);

    /**
     * Tells whether no value is in the range: its lower bound is above every value of the type.
     *
     * <p>{@link #getMin(Object)} gives {@code null} for such a range, as it does for a range without a lower bound.
     */
    default boolean isAboveAllValues(T param) {
        return false;
    }

    /**
     * Tells whether a range without a max bound and with a min bound holds every value from the min bound on, so
     * the values it tells apart end at its min bound.
     */
    default boolean isUnboundedWithoutMax() {
        return false;
    }

    default boolean useOriginalSource() {
        return false;
    }

}
