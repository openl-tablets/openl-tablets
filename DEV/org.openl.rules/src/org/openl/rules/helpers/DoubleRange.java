package org.openl.rules.helpers;

import java.beans.Transient;
import java.math.BigDecimal;
import java.math.BigInteger;
import jakarta.xml.bind.annotation.XmlRootElement;

import lombok.Getter;

import org.openl.binding.impl.cast.CastFactory;
import org.openl.rules.range.Range;
import org.openl.rules.range.RangeParser;


/**
 * The <code>DoubleRange</code> class stores range of floats. Examples : "1.2-3", "2 .. 4", "123.456 ... 1000.00001"
 * (Important: using of ".." and "..." requires spaces between numbers and separator).
 *
 * <p>A bound may group the thousands of its whole part with commas and may end with a {@code K}, {@code M} or
 * {@code B} multiplier, so {@code 1,234.5} is 1234.5 and {@code 2.5M} is 2500000. A comma must separate groups of
 * exactly three digits.
 */
// Range.equals already compares the bounds this range keeps, reading them through getType, getLeft and getRight.
// A parameter that is not read selects the overload by its type: the engine resolves casts and distances by signature.
@SuppressWarnings({"java:S1172", "java:S2160"})
@XmlRootElement
public class DoubleRange extends Range<Double> implements INumberRange {
    private static final int TO_DOUBLE_RANGE_CAST_DISTANCE = CastFactory.AFTER_FIRST_WAVE_CASTS_DISTANCE + 8;
    @Getter
    private double lowerBound;
    @Getter
    private double upperBound;

    private final Type type;

    public DoubleRange(double range) {
        lowerBound = range;
        upperBound = range;
        type = Type.DEGENERATE;
    }

    public DoubleRange(double lowerBound, double upperBound) {
        this.lowerBound = lowerBound;
        this.upperBound = upperBound;
        if (Double.isInfinite(upperBound)) {
            type = Type.LEFT_CLOSED;
        } else if (Double.isInfinite(lowerBound)) {
            type = Type.RIGHT_CLOSED;
        } else {
            type = Type.CLOSED;
        }
        validate();
    }

    private DoubleRange(double lowerBound, double upperBound, Type type) {
        this.lowerBound = lowerBound;
        this.upperBound = upperBound;
        this.type = type;
    }

    public DoubleRange() {
        lowerBound = 0;
        upperBound = 0;
        type = Type.DEGENERATE;
    }

    public DoubleRange(String range) {
        Type rangeType;
        try {
            rangeType = parseBounds(range);
        } catch (RuntimeException ex) {
            rangeType = parseVerbalBounds(range, ex);
        }
        this.type = rangeType;
        validate();
    }

    private Type parseBounds(String range) {
        var parser = parse(range);
        if (parser == null) {
            this.lowerBound = NumberBound.of(range.trim()).toDouble();
            this.upperBound = this.lowerBound;
            return Type.DEGENERATE;
        }
        return applyBounds(parser);
    }

    /**
     * Parses a range with bounds written in words, like "less than 5" or "5 and more".
     *
     * @param failure the failure to report when the range cannot be parsed this way either
     */
    private Type parseVerbalBounds(String range, RuntimeException failure) {
        if (!range.contains("less") && !range.contains("more")) {
            throw failure;
        }
        try {
            return applyBounds(parse(replaceVerbalBounds(range)));
        } catch (Exception ignore) {
            throw failure;
        }
    }

    private Type applyBounds(RangeParser parser) {
        var rangeType = parser.getType();
        var left = parser.getLeft();
        var right = parser.getRight();
        lowerBound = left == null ? Double.NEGATIVE_INFINITY : NumberBound.of(left).toDouble();
        upperBound = right == null ? Double.POSITIVE_INFINITY : NumberBound.of(right).toDouble();
        return rangeType;
    }

    /**
     * Returns true if converted value is truncated
     *
     * @param from converting number
     * @param to   converted double value
     * @return true if converted value is truncated
     */
    protected static boolean isTruncated(Number from, double to) {
        return from instanceof BigDecimal && Double.isInfinite(to);
    }

    @Override
    public boolean contains(Number n) {
        if (n == null || Double.isNaN(n.doubleValue())) {
            return false;
        }
        // a Float is read from its decimal text to keep the digits it shows
        return contains(n instanceof Float ? Double.parseDouble(n.toString()) : n.doubleValue());
    }

    @Override
    @Transient
    public Type getType() {
        return type;
    }

    @Override
    protected Double getLeft() {
        return lowerBound;
    }

    @Override
    protected Double getRight() {
        return upperBound;
    }

    @Override
    protected int compare(Double left, Double right) {
        return Double.compare(left, right);
    }

    public static DoubleRange autocast(byte x, DoubleRange y) {
        return new DoubleRange(x);
    }

    public static int distance(byte x, DoubleRange y) {
        return TO_DOUBLE_RANGE_CAST_DISTANCE;
    }

    public static DoubleRange autocast(short x, DoubleRange y) {
        return new DoubleRange(x);
    }

    public static int distance(short x, DoubleRange y) {
        return TO_DOUBLE_RANGE_CAST_DISTANCE;
    }

    public static DoubleRange autocast(int x, DoubleRange y) {
        return new DoubleRange(x);
    }

    public static int distance(int x, DoubleRange y) {
        return TO_DOUBLE_RANGE_CAST_DISTANCE;
    }

    // The widening to floating point is intended; an explicit cast here is reported as redundant (java:S1905).
    @SuppressWarnings("java:S9395")
    public static DoubleRange autocast(long x, DoubleRange y) {
        return new DoubleRange(x);
    }

    public static int distance(long x, DoubleRange y) {
        return TO_DOUBLE_RANGE_CAST_DISTANCE;
    }

    public static DoubleRange autocast(float x, DoubleRange y) {
        return new DoubleRange(new BigDecimal(String.valueOf(x)).doubleValue());
    }

    public static int distance(float x, DoubleRange y) {
        return TO_DOUBLE_RANGE_CAST_DISTANCE;
    }

    public static DoubleRange autocast(double x, DoubleRange y) {
        return new DoubleRange(x);
    }

    public static int distance(double x, DoubleRange y) {
        return TO_DOUBLE_RANGE_CAST_DISTANCE;
    }

    public static DoubleRange cast(BigInteger x, DoubleRange y) {
        return new DoubleRange(x.doubleValue());
    }

    public static int distance(BigInteger x, DoubleRange y) {
        return TO_DOUBLE_RANGE_CAST_DISTANCE;
    }

    public static DoubleRange cast(BigDecimal x, DoubleRange y) {
        return new DoubleRange(x.doubleValue());
    }

    public static int distance(BigDecimal x, DoubleRange y) {
        return TO_DOUBLE_RANGE_CAST_DISTANCE;
    }

    /**
     * Gives the range of decimal numbers with the bounds of a range of whole numbers.
     *
     * <p>A bound stays as it is written: an open one stays open, so {@code <5} holds 4.5 and does not hold 5. A side
     * without a bound has none in the result either, so {@code 5+} holds every number from 5 and the infinity.
     */
    // The widening to floating point is intended; an explicit cast here is reported as redundant (java:S1905).
    @SuppressWarnings("java:S9395")
    public static DoubleRange autocast(IntRange x, DoubleRange y) {
        var type = x.getType();
        return new DoubleRange(type.left == Bound.UNBOUND ? Double.NEGATIVE_INFINITY : x.getMin(),
                type.right == Bound.UNBOUND ? Double.POSITIVE_INFINITY : x.getMax(),
                type);
    }

}
