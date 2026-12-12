/*
 * Created on Mar 9, 2004
 *
 * Developed by OpenRules Inc. 2003-2004
 */

package org.openl.types.impl;

import java.lang.ref.WeakReference;
import java.lang.reflect.Array;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.IOpenIndex;
import org.openl.util.ArrayElements;
import org.openl.util.IntegerValuesUtils;

@RequiredArgsConstructor
public class ArrayFieldIndex implements IOpenIndex {
    @Getter
    private final IOpenClass elementType;
    private final IOpenField indexField;

    /** An array is looked up by a map of its keys from this length, once it has been asked this many times. */
    private static final int MAPPED_LENGTH = 16;
    private static final int MAPPED_AFTER = 4;

    /** The array asked last, the times it was asked in a row, and the places of its keys once they are mapped. */
    private record Asked(WeakReference<Object> array, int times, @Nullable Map<Object, Integer> places) {
    }

    private final AtomicReference<@Nullable Asked> asked = new AtomicReference<>();

    /**
     * Returns the first element whose index field equals the index, or {@code null} when none does.
     *
     * <p>A text index of a whole number field, as in {@code person["12"]}, is compared as the number it reads. A text
     * that is no whole number matches no element. Null elements and elements without a value of the field are
     * skipped.
     *
     * <p>A long array asked several times in a row, as a Data table is, is looked up by a map of its keys. An
     * element found by the map is returned when it still has the key; the array is searched through otherwise.
     */
    @Override
    public @Nullable Object getValue(Object container, @Nullable Object index) {
        var key = toKey(index);
        if (key == null) {
            return null;
        }
        var len = Array.getLength(container);
        if (len >= MAPPED_LENGTH) {
            var places = placesOf(container, len);
            var place = places == null ? null : places.get(key);
            var found = place == null ? null : ArrayElements.get(container, place);
            if (found != null && key.equals(indexField.get(found, null))) {
                return found;
            }
        }
        for (var i = 0; i < len; i++) {
            var obj = ArrayElements.get(container, i);
            if (obj != null && key.equals(indexField.get(obj, null))) {
                return obj;
            }
        }
        return null;
    }

    /** The places of the keys of an array, or {@code null} while the array has not been asked often enough. */
    private @Nullable Map<Object, Integer> placesOf(Object container, int len) {
        var last = asked.get();
        if (last == null || last.array.get() != container) {
            asked.set(new Asked(new WeakReference<>(container), 1, null));
            return null;
        }
        if (last.places != null || last.times < MAPPED_AFTER) {
            if (last.places == null) {
                asked.set(new Asked(last.array, last.times + 1, null));
            }
            return last.places;
        }
        var places = HashMap.<Object, Integer>newHashMap(len);
        for (var i = 0; i < len; i++) {
            var obj = ArrayElements.get(container, i);
            var key = obj == null ? null : indexField.get(obj, null);
            if (key != null) {
                places.putIfAbsent(key, i);
            }
        }
        asked.set(new Asked(last.array, last.times, places));
        return places;
    }

    private @Nullable Object toKey(@Nullable Object index) {
        var fieldClass = indexField.getType().getInstanceClass();
        if (index instanceof String text && IntegerValuesUtils.isIntegerValue(fieldClass)) {
            try {
                return IntegerValuesUtils.createNewObjectByType(fieldClass, text);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return index;
    }

    @Override
    public boolean isWritable() {
        return false;
    }

    @Override
    public void setValue(Object container, Object index, Object value) {
        throw new UnsupportedOperationException();
    }

}
