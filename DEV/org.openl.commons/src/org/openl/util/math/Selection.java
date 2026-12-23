package org.openl.util.math;

import java.util.Arrays;
import java.util.SplittableRandom;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * Puts the value of one place of the sorted order at that place of an array, without sorting the whole array.
 *
 * <p>After a selection the values before the place are not above its value, and the values after it are not below.
 * The time grows with the length of the array, not with the length times its logarithm as a sort does.
 *
 * <p>The array is divided by the middle of three of its values, taken at places no order of the values foresees. The
 * places are the same for every array of one length, so a selection always leaves an array the same way. Values
 * taken at the ends and in the middle made the time grow with the square of the length for a sorted array, for one
 * that rises and falls, and for one that repeats a run of values.
 *
 * @author Yury Molchan
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class Selection {

    /** Puts the value the sorted array has at the place there. */
    static void select(long[] a, int place) {
        var places = new SplittableRandom(a.length);
        var from = 0;
        var to = a.length - 1;
        while (from < to) {
            var pivot = middle(a[places.nextInt(from, to + 1)], a[places.nextInt(from, to + 1)],
                    a[places.nextInt(from, to + 1)]);
            var below = from;
            var above = to;
            var i = from;
            while (i <= above) {
                var value = a[i];
                if (value < pivot) {
                    a[i++] = a[below];
                    a[below++] = value;
                } else if (value > pivot) {
                    a[i] = a[above];
                    a[above--] = value;
                } else {
                    i++;
                }
            }
            if (place < below) {
                to = below - 1;
            } else if (place > above) {
                from = above + 1;
            } else {
                return;
            }
        }
    }

    /**
     * Puts the value the sorted array has at the place there. The values are ordered as {@link Double#compare}
     * orders them: a negative zero goes before a positive one. The array holds no NaN.
     */
    static void select(double[] a, int place) {
        var places = new SplittableRandom(a.length);
        var from = 0;
        var to = a.length - 1;
        while (from < to) {
            var pivot = middle(a[places.nextInt(from, to + 1)], a[places.nextInt(from, to + 1)],
                    a[places.nextInt(from, to + 1)]);
            var below = from;
            var above = to;
            var i = from;
            while (i <= above) {
                var value = a[i];
                if (value < pivot) {
                    a[i++] = a[below];
                    a[below++] = value;
                } else if (value > pivot) {
                    a[i] = a[above];
                    a[above--] = value;
                } else {
                    i++;
                }
            }
            if (place < below) {
                to = below - 1;
            } else if (place > above) {
                from = above + 1;
            } else {
                orderZeros(a, below, above);
                return;
            }
        }
    }

    /** Puts the negative zeros of a run of equal values before its positive ones. */
    private static void orderZeros(double[] a, int from, int to) {
        if (a[from] != 0) {
            return;
        }
        var negative = from;
        for (var i = from; i <= to; i++) {
            if (Double.doubleToRawLongBits(a[i]) != 0) {
                negative++;
            }
        }
        Arrays.fill(a, from, negative, -0.0);
        Arrays.fill(a, negative, to + 1, 0.0);
    }

    /** Puts the value the sorted array has at the place there. */
    static <T extends Comparable<T>> void select(T[] a, int place) {
        var places = new SplittableRandom(a.length);
        var from = 0;
        var to = a.length - 1;
        while (from < to) {
            var pivot = middle(a[places.nextInt(from, to + 1)], a[places.nextInt(from, to + 1)],
                    a[places.nextInt(from, to + 1)]);
            var below = from;
            var above = to;
            var i = from;
            while (i <= above) {
                var value = a[i];
                var compared = value.compareTo(pivot);
                if (compared < 0) {
                    a[i++] = a[below];
                    a[below++] = value;
                } else if (compared > 0) {
                    a[i] = a[above];
                    a[above--] = value;
                } else {
                    i++;
                }
            }
            if (place < below) {
                to = below - 1;
            } else if (place > above) {
                from = above + 1;
            } else {
                return;
            }
        }
    }

    private static long middle(long a, long b, long c) {
        return Math.clamp(c, Math.min(a, b), Math.max(a, b));
    }

    private static double middle(double a, double b, double c) {
        return Math.clamp(c, Math.min(a, b), Math.max(a, b));
    }

    private static <T extends Comparable<T>> T middle(T a, T b, T c) {
        var low = a.compareTo(b) <= 0 ? a : b;
        var high = low == a ? b : a;
        if (c.compareTo(low) <= 0) {
            return low;
        }
        return c.compareTo(high) <= 0 ? c : high;
    }
}
