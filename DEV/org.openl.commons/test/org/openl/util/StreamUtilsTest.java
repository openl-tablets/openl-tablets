package org.openl.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

class StreamUtilsTest {

    @Test
    void collectsAMapInTheOrderOfTheElements() {
        var map = Stream.of("delta", "alpha", "charlie", "bravo")
                .collect(StreamUtils.toLinkedMap(Function.identity(), String::length));

        assertInstanceOf(LinkedHashMap.class, map);
        assertEquals(List.of("delta", "alpha", "charlie", "bravo"), List.copyOf(map.keySet()));
        assertEquals(List.of(5, 5, 7, 5), List.copyOf(map.values()));
    }

    @Test
    void namesTheDuplicateKey() {
        var stream = Stream.of("apple", "avocado");
        var collector = StreamUtils.toLinkedMap((String fruit) -> fruit.charAt(0), Function.identity());

        var e = assertThrows(IllegalStateException.class, () -> stream.collect(collector));

        assertEquals("Duplicate key a", e.getMessage());
    }

    @Test
    void refusesANullValue() {
        var stream = Stream.of("apple");
        var collector = StreamUtils.toLinkedMap(Function.identity(), fruit -> null);

        assertThrows(NullPointerException.class, () -> stream.collect(collector));
    }

    @Test
    void keepsTheOrderOfAParallelStream() {
        var map = IntStream.range(0, 10_000)
                .boxed()
                .parallel()
                .collect(StreamUtils.toLinkedMap(Function.identity(), String::valueOf));

        assertEquals(IntStream.range(0, 10_000).boxed().toList(), List.copyOf(map.keySet()));
    }

    @Test
    void namesTheDuplicateKeyOfAParallelStream() {
        var stream = IntStream.range(0, 10_000).boxed().parallel();
        var collector = StreamUtils.toLinkedMap((Integer i) -> i == 9_999 ? 0 : i, String::valueOf);

        var e = assertThrows(IllegalStateException.class, () -> stream.collect(collector));

        assertTrue(e.getMessage().endsWith("Duplicate key 0"), e.getMessage());
    }

    @Test
    void collectsASortedSetOfTheComparator() {
        var set = Stream.of("b", "C", "a", "c").collect(StreamUtils.toTreeSet(String.CASE_INSENSITIVE_ORDER));

        assertInstanceOf(TreeSet.class, set);
        assertEquals(List.of("a", "b", "C"), List.copyOf(set));
    }
}
