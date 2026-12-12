package org.openl.util.math;

import static org.openl.rules.util.Arrays.removeNulls;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.function.DoubleBinaryOperator;
import java.util.function.IntToDoubleFunction;
import java.util.function.IntToLongFunction;

import org.openl.rules.util.DecimalArithmetic;

/**
 * @author DLiauchuk
 */
public final class MathUtils {

    private MathUtils() {
        // Utility class
    }

    private static long[] longs(int length, IntToLongFunction valueAt) {
        var result = new long[length];
        Arrays.setAll(result, valueAt);
        return result;
    }

    private static double[] doubles(int length, IntToDoubleFunction valueAt) {
        var result = new double[length];
        Arrays.setAll(result, valueAt);
        return result;
    }

    // SMALL
    public static <T extends Comparable<T>> T small(T[] values, int position) {
        if (values == null) {
            return null;
        }
        values = removeNulls(values);
        var index = toIndex(values.length, position);
        var nan = firstNaN(values);
        if (nan != null) {
            return nan;
        }
        var v = values.clone();
        Selection.select(v, index);
        return v[index];
    }

    public static Byte small(byte[] values, int position) {
        if (values == null) {
            return null;
        }
        var index = toIndex(values.length, position);
        var v = longs(values.length, i -> values[i]);
        Selection.select(v, index);
        return (byte) v[index];
    }

    public static Short small(short[] values, int position) {
        if (values == null) {
            return null;
        }
        var index = toIndex(values.length, position);
        var v = longs(values.length, i -> values[i]);
        Selection.select(v, index);
        return (short) v[index];
    }

    public static Integer small(int[] values, int position) {
        if (values == null) {
            return null;
        }
        var index = toIndex(values.length, position);
        var v = longs(values.length, i -> values[i]);
        Selection.select(v, index);
        return (int) v[index];
    }

    public static Long small(long[] values, int position) {
        if (values == null) {
            return null;
        }
        var index = toIndex(values.length, position);
        var v = values.clone();
        Selection.select(v, index);
        return v[index];
    }

    public static Float small(float[] values, int position) {
        if (values == null) {
            return null;
        }
        var index = toIndex(values.length, position);
        var selected = selected(doubles(values.length, i -> values[i]), index);
        return (float) selected;
    }

    public static Double small(double[] values, int position) {
        if (values == null) {
            return null;
        }
        var index = toIndex(values.length, position);
        var selected = selected(doubles(values.length, i -> values[i]), index);
        return selected;
    }

    // BIG
    public static <T extends Comparable<T>> T big(T[] values, int position) {
        if (values == null) {
            return null;
        }
        values = removeNulls(values);
        var index = toIndex(values.length, position);
        var nan = firstNaN(values);
        if (nan != null) {
            return nan;
        }
        var v = values.clone();
        Selection.select(v, v.length - 1 - index);
        return v[v.length - 1 - index];
    }

    public static Byte big(byte[] values, int position) {
        if (values == null) {
            return null;
        }
        var index = toIndex(values.length, position);
        var v = longs(values.length, i -> values[i]);
        Selection.select(v, v.length - 1 - index);
        return (byte) v[v.length - 1 - index];
    }

    public static Short big(short[] values, int position) {
        if (values == null) {
            return null;
        }
        var index = toIndex(values.length, position);
        var v = longs(values.length, i -> values[i]);
        Selection.select(v, v.length - 1 - index);
        return (short) v[v.length - 1 - index];
    }

    public static Integer big(int[] values, int position) {
        if (values == null) {
            return null;
        }
        var index = toIndex(values.length, position);
        var v = longs(values.length, i -> values[i]);
        Selection.select(v, v.length - 1 - index);
        return (int) v[v.length - 1 - index];
    }

    public static Long big(long[] values, int position) {
        if (values == null) {
            return null;
        }
        var index = toIndex(values.length, position);
        var v = values.clone();
        Selection.select(v, v.length - 1 - index);
        return v[v.length - 1 - index];
    }

    public static Float big(float[] values, int position) {
        if (values == null) {
            return null;
        }
        var index = toIndex(values.length, position);
        var selected = selected(doubles(values.length, i -> values[i]), values.length - 1 - index);
        return (float) selected;
    }

    public static Double big(double[] values, int position) {
        if (values == null) {
            return null;
        }
        var index = toIndex(values.length, position);
        var selected = selected(doubles(values.length, i -> values[i]), values.length - 1 - index);
        return selected;
    }

    // SMALL and BIG reject a position outside the array, an empty array included, by contract.
    @SuppressWarnings("javabugs:S6416")
    private static int toIndex(int length, int position) {
        var index = position - 1;
        if (index < 0 || length <= index) {
            throw new IllegalArgumentException(
                    "There is no position '%d' in the given array.".formatted(position));
        }
        return index;
    }

    /** The first NaN of the values, which is the result of a selection among them, or {@code null}. */
    private static <T> T firstNaN(T[] values) {
        for (var value : values) {
            if (isNaN(value)) {
                return value;
            }
        }
        return null;
    }

    /** The value the sorted values have at the index, or NaN when the values hold it. Changes the array. */
    private static double selected(double[] values, int index) {
        for (var value : values) {
            if (Double.isNaN(value)) {
                return Double.NaN;
            }
        }
        Selection.select(values, index);
        return values[index];
    }

    /** The least of the values after the index. */
    private static double leastAfter(double[] values, int index) {
        var least = values[index + 1];
        for (var i = index + 2; i < values.length; i++) {
            if (values[i] < least) {
                least = values[i];
            }
        }
        return least;
    }

    /** The least of the values after the index. */
    private static <T extends Comparable<T>> T leastAfter(T[] values, int index) {
        var least = values[index + 1];
        for (var i = index + 2; i < values.length; i++) {
            if (values[i].compareTo(least) < 0) {
                least = values[i];
            }
        }
        return least;
    }

    private static boolean isNaN(Object value) {
        return (value instanceof Double d && d.isNaN()) || (value instanceof Float f && f.isNaN());
    }

    // MEDIAN
    public static <T extends Number> Double median(T[] values) {
        return median(values, MathUtils::decimalMean);
    }

    public static Float median(Float[] values) {
        Double median = median(values, MathUtils::binaryMean);
        return median == null ? null : median.floatValue();
    }

    private static <T extends Number> Double median(T[] values, DoubleBinaryOperator mean) {
        if (values == null) {
            return null;
        }
        values = removeNulls(values);
        if (values.length == 0) {
            return null;
        }
        var numbers = values;
        return median(doubles(numbers.length, i -> numbers[i].doubleValue()), mean);
    }

    public static BigDecimal median(BigInteger[] values) {
        if (values == null) {
            return null;
        }
        values = removeNulls(values);
        var length = values.length;
        if (length == 0) {
            return null;
        }
        BigInteger[] copy = Arrays.copyOf(values, length);
        length--;
        var index = length >> 1;
        Selection.select(copy, index);
        if (length % 2 == 0) {
            return new BigDecimal(copy[index]);
        }
        var v = new BigDecimal(copy[index].add(leastAfter(copy, index)));
        return v.divide(BigDecimal.valueOf(2));
    }

    public static BigDecimal median(BigDecimal[] values) {
        if (values == null) {
            return null;
        }
        values = removeNulls(values);
        var length = values.length;
        if (length == 0) {
            return null;
        }
        BigDecimal[] copy = Arrays.copyOf(values, length);
        length--;
        var index = length >> 1;
        Selection.select(copy, index);
        if (length % 2 == 0) {
            return copy[index];
        }
        var v = copy[index].add(leastAfter(copy, index));
        return new BigDecimal("0.5").multiply(v);
    }

    public static Double median(double[] values) {
        return median(values, MathUtils::decimalMean);
    }

    private static Double median(double[] values, DoubleBinaryOperator mean) {
        if (values == null) {
            return null;
        }
        var length = values.length;
        if (length == 0) {
            return null;
        } else if (length == 1) {
            return values[0];
        } else if (length == 2) {
            return mean.applyAsDouble(values[0], values[1]);
        }
        double[] copy = Arrays.copyOf(values, length);
        length--;
        var index = length >> 1;
        var middle = selected(copy, index);
        if (length % 2 == 0 || Double.isNaN(middle)) {
            return middle;
        }
        return mean.applyAsDouble(middle, leastAfter(copy, index));
    }

    // The mean of the decimals the values show, rounded once, as the average of Double values is
    private static double decimalMean(double a, double b) {
        var sum = DecimalArithmetic.add(a, b);
        if (Double.isInfinite(sum) && Double.isFinite(a) && Double.isFinite(b)) {
            // The sum overflows, the halves do not: they are exact at that magnitude, so the mean is rounded once
            return a * 0.5 + b * 0.5;
        }
        return sum * 0.5;
    }

    // Float values compute in binary
    private static double binaryMean(double a, double b) {
        return (a + b) * 0.5;
    }

    public static Double median(byte[] values) {
        return values == null ? null : median(doubles(values.length, i -> values[i]));
    }

    public static Double median(short[] values) {
        return values == null ? null : median(doubles(values.length, i -> values[i]));
    }

    public static Double median(int[] values) {
        return values == null ? null : median(doubles(values.length, i -> values[i]));
    }

    // The widening to floating point is intended; an explicit cast here is reported as redundant (java:S1905).
    @SuppressWarnings("java:S9395")
    public static Double median(long[] values) {
        return values == null ? null : median(doubles(values.length, i -> values[i]));
    }

    public static Float median(float[] values) {
        Double median = values == null ? null : median(doubles(values.length, i -> values[i]), MathUtils::binaryMean);
        return median == null ? null : median.floatValue();
    }

}
