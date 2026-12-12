package org.openl.rules.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static org.openl.rules.util.Arrays.isEmpty;
import static org.openl.rules.util.Arrays.isNotEmpty;
import static org.openl.rules.util.Arrays.length;
import static org.openl.rules.util.Arrays.removeElement;
import static org.openl.rules.util.Arrays.slice;

import org.junit.jupiter.api.Test;

class ArraysTest {
    @Test
    void testIsEmpty() {
        assertTrue(isEmpty(null));
        assertTrue(isEmpty(new Object[0]));
        assertFalse(isEmpty(new Object[]{0}));
    }

    @Test
    void testIsNotEmpty() {
        assertFalse(isNotEmpty(null));
        assertFalse(isNotEmpty(new Object[0]));
        assertTrue(isNotEmpty(new Object[]{0}));
    }

    @Test
    void testLength() {
        assertEquals(0, length(null));
        assertEquals(0, length(new Object[0]));
        assertEquals(1, length(new Object[]{0}));
    }

    @Test
    void testSlice() {
        assertNull(slice(null, 0));
        assertArrayEquals(new Object[0], slice(new Object[0], 0));
        assertArrayEquals(new Object[]{5, 4, 3, 2, 1}, slice(new Object[]{5, 4, 3, 2, 1}, 0));
        assertArrayEquals(new Object[]{3, 2, 1}, slice(new Object[]{5, 4, 3, 2, 1}, 2));
        assertArrayEquals(new Object[]{2, 1}, slice(new Object[]{5, 4, 3, 2, 1}, -2));
        assertArrayEquals(new Object[0], slice(new Object[]{5, 4, 3, 2, 1}, 5));
    }

    @Test
    void testSlice2() {
        assertNull(slice(null, 0, 2));
        assertArrayEquals(new Object[0], slice(new Object[0], 0, -2));
        assertArrayEquals(new Object[]{5, 4, 3, 2}, slice(new Object[]{5, 4, 3, 2, 1}, 0, 4));
        assertArrayEquals(new Object[0], slice(new Object[]{5, 4, 3, 2, 1}, -55, -55));
        assertArrayEquals(new Object[]{3, 2}, slice(new Object[]{5, 4, 3, 2, 1}, 2, -1));
        assertArrayEquals(new Object[]{4, 3}, slice(new Object[]{5, 4, 3, 2, 1}, -4, 3));
        assertArrayEquals(new Object[0], slice(new Object[]{5, 4, 3, 2, 1}, -8, -5));
    }

    @Test
    void removeElementKeepsTheTypeOfTheArray() {
        String[] rest = removeElement(new String[]{"a", "b", "a"}, "a");
        assertArrayEquals(new String[]{"b", "a"}, rest);
        assertEquals(String[].class, rest.getClass());

        Number[] numbers = removeElement(new Number[]{1, 2.5}, 1);
        assertEquals(Number[].class, numbers.getClass());
        assertArrayEquals(new Number[]{2.5}, numbers);
    }

    @Test
    void removeElementOfALongArrayRemovesTheFirstOccurrencesOnly() {
        var array = new String[40];
        for (var i = 0; i < array.length; i++) {
            array[i] = i % 4 == 0 ? null : "v" + i % 10;
        }
        // "v1" twice removes two of its four occurrences; "absent" removes nothing; null removes the first null
        String[] rest = removeElement(array, "v1", "v2", "v1", "absent", null);

        var expected = new java.util.ArrayList<>(java.util.Arrays.asList(array));
        for (var element : new String[]{"v1", "v2", "v1", "absent", null}) {
            expected.remove(element);
        }
        assertArrayEquals(expected.toArray(new String[0]), rest);
        assertEquals(36, rest.length);
        assertEquals(String[].class, rest.getClass());
        assertEquals(40, removeElement(array, "a", "b").length);
    }
}
