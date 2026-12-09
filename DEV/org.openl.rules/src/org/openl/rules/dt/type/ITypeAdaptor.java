package org.openl.rules.dt.type;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Date;
import java.util.Objects;

public interface ITypeAdaptor<T, C extends Comparable<C>> {

    C convert(T param);

    C increment(C value);

    abstract class NumberTypeAdaptor<N extends Number, C extends Comparable<C>> implements ITypeAdaptor<N, C> {
        @Override
        @SuppressWarnings("unchecked")
        public C convert(N param) {
            return (C) param;
        }

    }

    /**
     * Compares texts in the order of {@link String#compareTo}.
     *
     * <p>The text that comes right after a value is the value followed by the character of code 0: no text lies
     * between the two, so {@code text > value} holds exactly when {@code text >= next}.
     */
    ITypeAdaptor<String, String> STRING = new ITypeAdaptor<>() {

        @Override
        public String convert(String param) {
            return param;
        }

        @Override
        public String increment(String value) {
            requireValue(value);
            return value + Character.MIN_VALUE;
        }

    };

    ITypeAdaptor<Byte, Byte> BYTE = new NumberTypeAdaptor<>() {
        @Override
        public Byte increment(Byte value) {
            requireValue(value);
            if (value.equals(Byte.MAX_VALUE)) {
                return null;
            }
            return (byte) (value + 1);
        }

    };

    ITypeAdaptor<Short, Short> SHORT = new NumberTypeAdaptor<>() {
        @Override
        public Short increment(Short value) {
            requireValue(value);
            if (value.equals(Short.MAX_VALUE)) {
                return null;
            }

            return (short) (value + 1);
        }
    };

    ITypeAdaptor<Integer, Integer> INT = new NumberTypeAdaptor<>() {

        @Override
        public Integer increment(Integer value) {
            requireValue(value);
            if (value.equals(Integer.MAX_VALUE)) {
                return null;
            }
            return value + 1;
        }

    };

    ITypeAdaptor<Long, Long> LONG = new NumberTypeAdaptor<>() {

        @Override
        public Long increment(Long value) {
            requireValue(value);
            if (value.equals(Long.MAX_VALUE)) {
                return null;
            }
            return value + 1;
        }

    };

    ITypeAdaptor<Double, Double> DOUBLE = new NumberTypeAdaptor<>() {

        @Override
        public Double increment(Double value) {
            if (value.isNaN()) {
                return Double.NaN;
            }
            if (value.isInfinite()) {
                return value;
            }
            return value + Math.ulp(value);
        }

    };

    ITypeAdaptor<Float, Float> FLOAT = new NumberTypeAdaptor<>() {

        @Override
        public Float increment(Float value) {
            if (value.isNaN()) {
                return Float.NaN;
            }
            if (value.isInfinite()) {
                return value;
            }
            return value + Math.ulp(value);
        }

    };

    ITypeAdaptor<BigInteger, BigInteger> BIGINTEGER = new NumberTypeAdaptor<>() {
        @Override
        public BigInteger increment(BigInteger value) {
            return value.add(BigInteger.ONE);
        }
    };

    /**
     * Compares {@link BigDecimal} values. No value comes right after another one, so it cannot make an exclusive
     * bound inclusive.
     */
    ITypeAdaptor<BigDecimal, BigDecimal> BIGDECIMAL = new NumberTypeAdaptor<>() {
        @Override
        public BigDecimal increment(BigDecimal value) {
            throw new UnsupportedOperationException("No BigDecimal comes right after another one");
        }

    };

    /**
     * Compares dates by the milliseconds they stand for, the time of day included.
     */
    ITypeAdaptor<Date, Long> DATE = new ITypeAdaptor<>() {

        @Override
        public Long convert(Date date) {
            return date == null ? null : date.getTime();
        }

        @Override
        public Long increment(Long value) {
            return LONG.increment(value);
        }

    };

    private static void requireValue(Object value) {
        Objects.requireNonNull(value, "value cannot be null");
    }
}
