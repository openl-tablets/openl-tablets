package org.openl.util;

import java.lang.reflect.Array;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ArrayTool {

    public static final Object[] ZERO_OBJECT = {};

    /** The most comparisons of two arrays, element by element, that cost less than a set of the elements. */
    private static final int LINEAR_SEARCH_LIMIT = 64;

    public static boolean contains(@Nullable Object array, Object test) {
        if (array == null) {
            return false;
        }
        var size = Array.getLength(array);
        for (var i = 0; i < size; i++) {
            Object obj = ArrayElements.get(array, i);
            if (Objects.equals(test, obj)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Returns true if array container contains all the elements of array testArray
     */

    public static <T> boolean containsAll(T @Nullable[] container, T @Nullable[] testArray) {
        if (container == null || testArray == null) {
            return false;
        }
        for (T element : testArray) {
            if (!contains(container, element)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether the array holds each element of the tested one, compared as {@link Objects#equals} compares the
     * elements, a primitive as its wrapper.
     *
     * <p>Only for arrays of primitives and of texts: their {@code hashCode} agrees with their {@code equals}.
     */
    private static boolean containsEach(Object array, Object tested) {
        var count = Array.getLength(tested);
        var elements = elementsOf(array, count);
        for (var i = 0; i < count; i++) {
            var element = ArrayElements.get(tested, i);
            if (elements == null ? !contains(array, element) : !elements.contains(element)) {
                return false;
            }
        }
        return true;
    }

    /**
     * The elements of the array as a set, to look many values up in a long array without reading it for each of
     * them, or {@code null} when reading the array is cheaper than making the set.
     */
    private static @Nullable Set<@Nullable Object> elementsOf(Object array, int lookups) {
        var size = Array.getLength(array);
        if ((long) size * lookups <= LINEAR_SEARCH_LIMIT) {
            return null;
        }
        Set<@Nullable Object> elements = HashSet.newHashSet(size);
        for (var i = 0; i < size; i++) {
            elements.add(ArrayElements.get(array, i));
        }
        return elements;
    }

    /**
     * Checks that array is not empty.
     * <p>
     * Used the following rules for checking: isEmpty (null) -> true; isEmpty (new Object[] {}) -> true; isEmpty (new
     * Object[] {null, null, ....}) -> true; isEmpty (new Object[] {null, ..., <not null value>, ...}) -> false.
     *
     * @return true if array is empty; false - otherwise
     */
    public static boolean isEmpty(Object @Nullable[] array) {
        if (array != null) {
            for (Object element : array) {
                if (element != null) {
                    return false;
                }
            }
        }
        return true;
    }

    public static boolean containsAll(int @Nullable[] ary1, int @Nullable[] ary2) {
        return ary1 != null && ary2 != null && containsEach(ary1, ary2);
    }

    public static boolean containsAll(byte @Nullable[] ary1, byte @Nullable[] ary2) {
        return ary1 != null && ary2 != null && containsEach(ary1, ary2);
    }

    public static boolean containsAll(short @Nullable[] ary1, short @Nullable[] ary2) {
        return ary1 != null && ary2 != null && containsEach(ary1, ary2);
    }

    public static boolean containsAll(long @Nullable[] ary1, long @Nullable[] ary2) {
        return ary1 != null && ary2 != null && containsEach(ary1, ary2);
    }

    public static boolean containsAll(char @Nullable[] ary1, char @Nullable[] ary2) {
        return ary1 != null && ary2 != null && containsEach(ary1, ary2);
    }

    public static boolean containsAll(float @Nullable[] ary1, float @Nullable[] ary2) {
        return ary1 != null && ary2 != null && containsEach(ary1, ary2);
    }

    public static boolean containsAll(String @Nullable[] ary1, String @Nullable[] ary2) {
        return ary1 != null && ary2 != null && containsEach(ary1, ary2);
    }

    public static boolean containsAll(double @Nullable[] ary1, double @Nullable[] ary2) {
        return ary1 != null && ary2 != null && containsEach(ary1, ary2);
    }

    public static boolean containsAll(boolean @Nullable[] ary1, boolean @Nullable[] ary2) {
        return ary1 != null && ary2 != null && containsEach(ary1, ary2);
    }

    // Rules reach it through RulesUtils.intersection, where a null array gives a null result.
    @SuppressWarnings("java:S1168")
    public static String @Nullable[] intersection(String @Nullable[] ary1, String @Nullable[] ary2) {
        if (ary1 == null || ary2 == null) {
            return null;
        }
        var elements = elementsOf(ary1, ary2.length);
        return Arrays.stream(ary2)
                .filter(s -> elements == null ? contains(ary1, s) : elements.contains(s))
                .toArray(String[]::new);
    }

    /**
     * Converts given object to array object. Used the following rules:
     * <ul>
     * <li>if object is null - result is null
     * <li>if object is array - result is array of objects. If input array is array of primitive types - result is array
     * of appropriate wrapper types.
     * <li>if object is not array - result is array with one element
     * </ul>
     *
     * @param object input object
     * @return array of objects
     */
    // Public utility contract: a null object gives a null result, as documented.
    @SuppressWarnings("java:S1168")
    public static Object @Nullable[] toArray(@Nullable Object object) {
        if (object == null) {
            return null;
        }
        final Class<?> clazz = object.getClass().isArray() ? object.getClass().getComponentType() : object.getClass();
        final Class<?> componentType = clazz.isPrimitive() ? ClassUtils.primitiveToWrapper(clazz) : clazz;

        int size = object.getClass().isArray() ? Array.getLength(object) : 1;
        final var newArray = (Object[]) Array.newInstance(componentType, size);
        for (var i = 0; i < size; i++) {
            newArray[i] = ArrayElements.get(object, i);
        }
        return newArray;
    }

}
