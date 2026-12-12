package org.openl.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Arrays are compared the same way whether they are short, and read element by element, or long, and looked up in
 * a set.
 *
 * @author Yury Molchan
 */
class ArrayToolTest {

    @ParameterizedTest
    @ValueSource(ints = {3, 200})
    void containsAllFindsEachNumber(int size) {
        var numbers = IntStream.range(0, size).map(i -> i * 3).toArray();
        var reversed = IntStream.range(0, size).map(i -> (size - 1 - i) * 3).toArray();
        var other = reversed.clone();
        other[size / 2] = 1;

        assertTrue(ArrayTool.containsAll(numbers, reversed));
        assertTrue(ArrayTool.containsAll(numbers, new int[0]));
        assertFalse(ArrayTool.containsAll(numbers, other));
        assertFalse(ArrayTool.containsAll(numbers, null));
        assertFalse(ArrayTool.containsAll(null, numbers));
    }

    @ParameterizedTest
    @ValueSource(ints = {3, 200})
    void containsAllComparesNumbersAsTheirWrappersDo(int size) {
        var doubles = new double[size];
        doubles[0] = Double.NaN;
        doubles[1] = -0.0;
        var tested = new double[size];
        java.util.Arrays.fill(tested, Double.NaN);

        assertTrue(ArrayTool.containsAll(doubles, tested));
        tested[size - 1] = 0.0;
        // 0.0 is among the other elements, and -0.0 is another number for a wrapper
        assertTrue(ArrayTool.containsAll(doubles, tested));
        assertFalse(ArrayTool.containsAll(new double[]{-0.0, Double.NaN}, tested));
    }

    @ParameterizedTest
    @ValueSource(ints = {3, 200})
    void containsAllAndIntersectionLookUpTexts(int size) {
        var texts = IntStream.range(0, size).mapToObj(i -> i == 1 ? null : "code-" + i).toArray(String[]::new);
        var tested = new String[]{"code-2", null, "code-0", "code-2"};

        assertTrue(ArrayTool.containsAll(texts, tested));
        assertFalse(ArrayTool.containsAll(texts, new String[]{"code-2", "none"}));
        assertArrayEquals(tested, ArrayTool.intersection(texts, tested));
        var longer = IntStream.range(0, size).mapToObj(i -> i % 2 == 0 ? "code-2" : "none").toArray(String[]::new);
        var kept = IntStream.range(0, (size + 1) / 2).mapToObj(i -> "code-2").toArray(String[]::new);
        assertArrayEquals(kept, ArrayTool.intersection(texts, longer));
    }

    @Test
    void intersectionOfNoArrayIsNoArray() {
        assertNull(ArrayTool.intersection(null, new String[]{"a"}));
        assertNull(ArrayTool.intersection(new String[]{"a"}, null));
    }
}
