package org.openl.util;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collector;
import java.util.stream.Collectors;

/**
 * Set of utilities for Java Streams.
 *
 * @author Yury Molchan
 */
public final class StreamUtils {

    private StreamUtils() {
        // Utility class
    }

    /**
     * Collects the elements of a stream into a map that keeps their order.
     *
     * <p>Two elements with the same key fail with an {@link IllegalStateException} that names the key. A
     * {@code null} value fails with a {@link NullPointerException}.
     */
    public static <T, K, U> Collector<T, ?, Map<K, U>> toLinkedMap(Function<? super T, ? extends K> keyMapper,
                                                                   Function<? super T, ? extends U> valueMapper) {
        return Collector.<T, Map<K, U>>of(LinkedHashMap::new,
                (map, element) -> putUnique(map, keyMapper.apply(element), valueMapper.apply(element)),
                (left, right) -> {
                    right.forEach((key, value) -> putUnique(left, key, value));
                    return left;
                });
    }

    private static <K, U> void putUnique(Map<K, U> map, K key, U value) {
        if (map.putIfAbsent(key, Objects.requireNonNull(value)) != null) {
            throw new IllegalStateException("Duplicate key %s".formatted(key));
        }
    }

    /**
     * To use with Java Streams to collect in tree set with custom order
     */
    public static <T> Collector<T, ?, Set<T>> toTreeSet(Comparator<? super T> comparator) {
        return Collectors.toCollection(() -> new TreeSet<>(comparator));
    }
}
