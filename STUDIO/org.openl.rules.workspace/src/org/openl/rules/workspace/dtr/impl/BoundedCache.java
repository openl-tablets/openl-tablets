package org.openl.rules.workspace.dtr.impl;

import java.util.LinkedHashMap;
import java.util.SequencedMap;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * A small synchronized least-recently-used cache.
 *
 * <p>The cache accepts non-null keys and values. Entries beyond the configured capacity are evicted.
 */
@NullMarked
final class BoundedCache<K, V> {

    private final int capacity;
    private final SequencedMap<K, V> entries = new LinkedHashMap<>(16, 0.75f, true);

    BoundedCache(int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("Cache capacity must be positive.");
        }
        this.capacity = capacity;
    }

    synchronized @Nullable V get(K key) {
        return entries.get(key);
    }

    synchronized void putIfAbsent(K key, V value) {
        if (!entries.containsKey(key)) {
            entries.put(key, value);
            if (entries.size() > capacity) {
                entries.pollFirstEntry();
            }
        }
    }

    synchronized int size() {
        return entries.size();
    }
}
