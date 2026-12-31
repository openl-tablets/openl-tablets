package org.openl.rules.util;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;

import org.jspecify.annotations.Nullable;

import org.openl.rules.annotations.ArrayResultType;
import org.openl.rules.annotations.NonNullLiteral;
import org.openl.rules.annotations.Pure;

/**
 * A set of util methods to work with arrays.
 * <p>
 * A function that returns an array keeps the type of the array it gets, a primitive array such as {@code int[]}
 * included, while {@code addElement} takes the closest common type of the array and the added elements, see
 * {@link ArrayResultType}.
 * <p>
 * Note: For OpenL rules only! Don't use it in Java code.
 *
 * @author Yury Molchan
 */
public final class Arrays {

    private Arrays() {
        // Utility class
    }

    /**
     * Checks if an array is empty or null.
     *
     * @param array the array to test
     * @return true if the array is empty or null
     */
    @Pure
    public static <T> boolean isEmpty(T[] array) {
        return array == null || array.length == 0;
    }

    /**
     * Checks if an array is NOT empty or null.
     *
     * @param array the array to test
     * @return true if the array is NOT empty or null
     */
    @Pure
    public static <T> boolean isNotEmpty(T[] array) {
        return !isEmpty(array);
    }

    @Pure
    public static <T> int length(T[] array) {
        return array == null ? 0 : array.length;
    }

    // ADD

    /**
     * <p>
     * Inserts the specified element at the specified position in the array. Shifts the element currently at that
     * position (if any) and any subsequent elements to the right (adds one to their indices).
     * </p>
     * <p/>
     * <p>
     * This method returns a new array with the same elements of the input array plus the given element on the specified
     * position. The component type of the returned array is always the same as that of the input array.
     * </p>
     * <p/>
     * <p>
     * If the input array is <code>null</code>, a new one element array is returned whose component type is the same as
     * the element.
     * </p>
     * <p/>
     *
     * <pre>
     * Arrays.addElement(null, 0, null)      = [null]
     * Arrays.addElement(null, 0, "a")       = ["a"]
     * Arrays.addElement(["a"], 1, null)     = ["a", null]
     * Arrays.addElement(["a"], 1, "b")      = ["a", "b"]
     * Arrays.addElement(["a", "b"], 2, "c") = ["a", "b", "c"]
     * </pre>
     *
     * @param array    the array to add the element to, may be <code>null</code>
     * @param index    the position of the new object
     * @param elements the objects to add
     * @return A new array containing the existing elements and the new element
     * @throws IndexOutOfBoundsException if the index is out of range (index < 0 || index > array.length).
     */
    @ArrayResultType(ArrayResultType.Kind.WIDENED)
    public static <T> T[] addElement(T[] array, int index, @NonNullLiteral T... elements) {
        if (elements == null) {
            return array;
        }
        if (array == null) {
            return elements;
        }
        Class<?> componentType;
        Class<?> arrayComponentType = array.getClass().getComponentType();
        Class<?> elementsComponentType = elements.getClass().getComponentType();
        if (arrayComponentType.isAssignableFrom(elementsComponentType)) {
            componentType = arrayComponentType;
        } else if (elementsComponentType.isAssignableFrom(arrayComponentType)) {
            componentType = elementsComponentType;
        } else {
            componentType = Object.class;
        }
        var result = (Object[]) Array.newInstance(componentType, array.length + elements.length);
        System.arraycopy(array, 0, result, 0, index);
        System.arraycopy(elements, 0, result, index, elements.length);
        System.arraycopy(array, index, result, index + elements.length, array.length - index);

        return (T[]) result;
    }

    // Rule function: a null array with a null element gives a null result, which rules rely on.
    @SuppressWarnings("java:S1168")
    @ArrayResultType(ArrayResultType.Kind.WIDENED)
    public static <T> T[] addElement(T[] array, int index, T element) {
        if (array == null && element == null) {
            return null;
        }
        Object oneElementArray = Array
                .newInstance(element != null ? element.getClass() : array.getClass().getComponentType(), 1);
        if (element != null) {
            Array.set(oneElementArray, 0, element);
        }
        return addElement(array, index, (T[]) oneElementArray);
    }

    // SLICE
    @ArrayResultType(ArrayResultType.Kind.SAME)
    public static <T> T[] slice(T[] values, int startIndexInclusive) {
        return slice(values, startIndexInclusive, Integer.MAX_VALUE);
    }

    @ArrayResultType(ArrayResultType.Kind.SAME)
    public static <T> T[] slice(T[] values, int startIndexInclusive, int endIndexExclusive) {
        if (isEmpty(values)) {
            return values;
        }
        // handle negatives
        var size = values.length;
        if (endIndexExclusive < 0) {
            endIndexExclusive = size + endIndexExclusive; // remember end is negative
        }
        if (startIndexInclusive < 0) {
            startIndexInclusive = size + startIndexInclusive; // remember start is negative

        }

        // check length next
        if (endIndexExclusive > size) {
            endIndexExclusive = size;
        }

        if (startIndexInclusive < 0) {
            startIndexInclusive = 0;
        }
        if (endIndexExclusive < 0) {
            endIndexExclusive = 0;
        }

        final var newSize = endIndexExclusive - startIndexInclusive;
        if (newSize == size && startIndexInclusive == 0) {
            return values;
        }

        if (newSize <= 0) {
            return (T[]) Array.newInstance(values.getClass().getComponentType(), 0);
        }
        return java.util.Arrays.copyOfRange(values, startIndexInclusive, endIndexExclusive);
    }

    /**
     * Removes the first occurrence of the specified element from the specified array. All subsequent elements are
     * shifted to the left (substracts one from their indices). If the array does not contains such an element, no
     * elements are removed from the array. <br />
     * <br />
     * <p/>
     * This method returns a new array with the same elements of the input array except the first occurrence of the
     * specified element. The component type of the returned array is always the same as that of the input array. <br />
     * <br />
     * <p/>
     * <code>
     * ArrayUtils.removeElement(null, "a")            = null        <br />
     * ArrayUtils.removeElement([], "a")              = []          <br />
     * ArrayUtils.removeElement(["a"], "b")           = ["a"]       <br />
     * ArrayUtils.removeElement(["a", "b"], "a")      = ["b"]       <br />
     * ArrayUtils.removeElement(["a", "b", "a"], "a") = ["b", "a"]  <br />
     * </code>
     *
     * @param array    the array to remove the element from, may be null
     * @return the element to be removed
     */
    // Rule function: a null array gives a null result, as documented.
    @SuppressWarnings("java:S1168")
    @ArrayResultType(ArrayResultType.Kind.SAME)
    public static <T, E extends T> T[] removeElement(T[] array, E... elements) {
        if (array == null) {
            return null;
        }
        if (elements == null) {
            return array;
        }
        if ((long) array.length * elements.length > SEARCHES_WORTH_A_MAP) {
            return removeCounted(array, elements);
        }
        var result = new ArrayList<>(java.util.Arrays.asList(array));
        java.util.Arrays.stream(elements).forEach(result::remove);
        return result.toArray((T[]) Array.newInstance(array.getClass().getComponentType(), 0));
    }

    /** The comparisons of a search element by element, past which the elements to remove are counted in a map. */
    private static final int SEARCHES_WORTH_A_MAP = 64;

    /**
     * Removes the elements in one pass over the array: an element given several times removes as many of its first
     * occurrences.
     */
    private static <T> T[] removeCounted(T[] array, Object[] elements) {
        var toRemove = HashMap.<@Nullable Object, Integer>newHashMap(elements.length);
        for (var element : elements) {
            toRemove.merge(element, 1, Integer::sum);
        }
        var result = (T[]) Array.newInstance(array.getClass().getComponentType(), array.length);
        var size = 0;
        for (var value : array) {
            var left = toRemove.get(value);
            if (left == null) {
                result[size++] = value;
            } else if (left == 1) {
                toRemove.remove(value);
            } else {
                toRemove.put(value, left - 1);
            }
        }
        return java.util.Arrays.copyOf(result, size);
    }

    /**
     * Return a new array without null elements
     *
     * @param elements whose null elements should be removed
     * @return array without null elements
     */
    @ArrayResultType(ArrayResultType.Kind.SAME)
    public static <T> T[] removeNulls(T... elements) {
        if (isEmpty(elements)) {
            return elements;
        }

        // Count non-nulls elements to create an array with appropriate size.
        var count = 0;
        for (T value : elements) {
            if (value != null) {
                count++;
            }
        }

        if (count == elements.length) {
            // No null elements, so return the same array.
            return elements;
        }

        // Copy non-null elements to the result array.
        Class<?> componentType = elements.getClass().getComponentType();
        var result = (T[]) Array.newInstance(componentType, count);
        var i = 0;
        for (T value : elements) {
            if (value != null) {
                result[i] = value;
                i++;
            }
        }
        return result;
    }

    /**
     * Returns {@code true} if the input elements exist, and they do not contain {@code null} elements.
     */
    public static <T> boolean noNulls(T... values) {
        if (isEmpty(values)) {
            return false;
        }
        for (T item : values) {
            if (item == null) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns a copy of the specified array into ascending order, according to the {@linkplain Comparable natural
     * ordering} of its elements. All elements in the array must implement the {@link Comparable} interface.
     * Furthermore, all elements in the array must be <i>mutually comparable</i> (that is, {@code e1.compareTo(e2)} must
     * not throw a {@code ClassCastException} for any elements {@code e1} and {@code e2} in the array).
     * <p/>
     * {@code null} values are kept in the tail.
     * <p/>
     * <p/>
     * This sort is guaranteed to be <i>stable</i>: equal elements will not be reordered as a result of the sort.
     *
     * @param values the array to be sorted
     * @return a sorted array
     */
    @SuppressWarnings("unchecked")
    @ArrayResultType(ArrayResultType.Kind.SAME)
    public static <T extends Comparable<T>> T[] sort(T... values) {
        if (isEmpty(values)) {
            return values;
        }
        var sortedArray = values.clone();
        java.util.Arrays.sort(sortedArray, Comparator.nullsLast(Comparator.naturalOrder()));
        return sortedArray;
    }

}
