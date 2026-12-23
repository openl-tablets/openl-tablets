package org.openl.util.math;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Comparator;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.IntUnaryOperator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A selection gives the value a sort gives at the same place, and the functions built on it the results of a sort.
 *
 * @author Yury Molchan
 */
class SelectionTest {

    @Test
    void theSelectedValueIsTheOneOfTheSortedArray() {
        var random = new SplittableRandom(11);
        for (var round = 0; round < 300; round++) {
            var length = random.nextInt(1, 200);
            // Few different values, so that many are equal, in every other round
            var bound = round % 2 == 0 ? 5 : 1_000_000;
            var longs = new long[length];
            var doubles = new double[length];
            var texts = new String[length];
            for (var i = 0; i < length; i++) {
                longs[i] = random.nextLong(-bound, bound);
                doubles[i] = longs[i] == 0 && random.nextBoolean() ? -0.0 : longs[i] / 4.0;
                texts[i] = Long.toString(longs[i]);
            }
            var place = random.nextInt(length);
            assertSelected(longs, doubles, texts, place);
        }
    }

    private static void assertSelected(long[] longs, double[] doubles, String[] texts, int place) {
        var sortedLongs = longs.clone();
        var sortedDoubles = doubles.clone();
        var sortedTexts = texts.clone();
        Arrays.sort(sortedLongs);
        Arrays.sort(sortedDoubles);
        Arrays.sort(sortedTexts);

        Selection.select(longs, place);
        Selection.select(doubles, place);
        Selection.select(texts, place);

        assertEquals(sortedLongs[place], longs[place]);
        // The bits tell a negative zero from a positive one
        assertEquals(Double.doubleToRawLongBits(sortedDoubles[place]), Double.doubleToRawLongBits(doubles[place]));
        assertEquals(sortedTexts[place], texts[place]);
        for (var i = 0; i < longs.length; i++) {
            assertEquals(i < place, i < place && longs[i] <= longs[place]);
            assertEquals(i > place, i > place && longs[i] >= longs[place]);
        }
        Arrays.sort(longs);
        assertArrayEquals(sortedLongs, longs);
    }

    @Test
    void smallBigAndMedianGiveTheResultsOfASort() {
        var random = new SplittableRandom(5);
        for (var round = 0; round < 200; round++) {
            var length = random.nextInt(1, 60);
            var numbers = new Double[length];
            var whole = new int[length];
            var decimals = new BigDecimal[length];
            for (var i = 0; i < length; i++) {
                whole[i] = random.nextInt(-20, 20);
                numbers[i] = whole[i] / 2.0;
                decimals[i] = BigDecimal.valueOf(whole[i]);
            }
            var sorted = whole.clone();
            Arrays.sort(sorted);
            var position = random.nextInt(1, length + 1);

            assertEquals(sorted[position - 1], MathUtils.small(whole, position));
            assertEquals(sorted[length - position], MathUtils.big(whole, position));
            assertEquals(sorted[position - 1] / 2.0, MathUtils.small(numbers, position));
            assertEquals(sorted[length - position] / 2.0, MathUtils.big(numbers, position));
            var median = (sorted[(length - 1) / 2] + sorted[length / 2]) / 2.0;
            assertEquals(median, MathUtils.median(whole));
            assertEquals(median / 2.0, MathUtils.median(numbers));
            assertEquals(0, BigDecimal.valueOf(median).compareTo(MathUtils.median(decimals)));
        }
    }

    /** A value that counts how many times it is compared. */
    private record Counted(int value, AtomicLong comparisons) implements Comparable<Counted> {
        @Override
        public int compareTo(Counted other) {
            comparisons.incrementAndGet();
            return Integer.compare(value, other.value);
        }
    }

    private static long comparisonsOfASelection(int length, IntUnaryOperator valueAt, int place) {
        var comparisons = new AtomicLong();
        var values = new Counted[length];
        Arrays.setAll(values, i -> new Counted(valueAt.applyAsInt(i), comparisons));
        var sorted = values.clone();
        Arrays.sort(sorted, Comparator.comparingInt(Counted::value));
        comparisons.set(0);

        Selection.select(values, place);

        assertEquals(sorted[place].value(), values[place].value());
        return comparisons.get();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ascending", "descending", "rising and falling", "falling and rising", "repeating"})
    void aSelectionInAnOrderedArrayTakesTimeOfItsLength(String order) {
        var length = 20_000;
        IntUnaryOperator valueAt = switch (order) {
            case "ascending" -> i -> i;
            case "descending" -> i -> -i;
            case "rising and falling" -> i -> Math.min(i, length - i);
            case "falling and rising" -> i -> Math.abs(i - length / 2);
            default -> i -> i % 100;
        };
        for (var place : new int[]{0, 2, length / 4, length / 2, length - 3, length - 1}) {
            var comparisons = comparisonsOfASelection(length, valueAt, place);

            // A selection of an array in no order compares each value about 3 times
            assertTrue(comparisons < 10L * length, () -> "place " + place + ": " + comparisons + " comparisons");
        }
    }

    @Test
    void aNaNAmongTheValuesIsTheResult() {
        assertEquals(Double.NaN, MathUtils.small(new Double[]{3.0, Double.NaN, 1.0}, 1));
        assertEquals(Double.NaN, MathUtils.big(new double[]{3.0, Double.NaN, 1.0}, 1));
        assertEquals(Float.NaN, MathUtils.small(new float[]{3f, Float.NaN, 1f}, 2));
        assertEquals(Double.NaN, MathUtils.median(new double[]{3.0, Double.NaN, 1.0, 2.0}));
    }
}
