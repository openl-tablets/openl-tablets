package org.openl.rules.data;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

import lombok.AccessLevel;
import lombok.Setter;
import org.jspecify.annotations.Nullable;

public class DatatypeArrayMultiRowElementContext {
    private final Map<String, Map<Integer, Element>> arrayIndexes = new HashMap<>();
    @Setter(AccessLevel.PACKAGE)
    private Map<String, ExpectedElements.Lines> expectedElements = Map.of();
    private final Set<Object> valuesOfRows = Collections.newSetFromMap(new IdentityHashMap<>());

    /**
     * Remembers an array or a collection that the rows set to a field.
     */
    public void addValueOfRows(Object values) {
        valuesOfRows.add(values);
    }

    /**
     * Checks whether the rows set the array or the collection, as opposed to a default value of the field.
     */
    public boolean isValueOfRows(@Nullable Object values) {
        return values != null && valuesOfRows.contains(values);
    }

    /** The elements a test case expects in its lines, or {@code null} for a collection it expects no elements of. */
    ExpectedElements.@Nullable Lines getExpectedElements(String array) {
        return expectedElements.get(array);
    }

    /** Whether the current row defines an expected element of the collection. */
    boolean isInExpectedElement(String array) {
        var lines = expectedElements.get(array);
        return lines != null && row < lines.indexes().length && lines.indexes()[row] >= 0;
    }

    /** Whether an expected element of the collection starts on the current row. */
    boolean startsExpectedElement(String array) {
        return isInExpectedElement(array) && expectedElements.get(array).starts()[row];
    }

    @Setter
    private int row;

    @Setter
    private boolean rowValueIsTheSameAsPrevious;

    /**
     * Whether the current row has blank cells for the collection element and the objects nested in it.
     */
    @Setter
    private boolean rowValueIsEmpty;

    /**
     * Returns the index of the collection element that the current row defines.
     *
     * <p>A row continues the element of the previous row when its values are the same. Otherwise, it defines the
     * next element of the same collection. A row that set nothing in the collection, such as a blank cell of
     * references, is passed over: the next row is compared with the row before it.
     *
     * <p>Rows without values before the first element of a collection define no element. The first row with values
     * defines the first element, so the collection does not start with an empty element. After the first element, an
     * empty row is compared with the previous row as any other row.
     *
     * <p>The elements of an expected result are told by {@link ExpectedElements} instead.
     *
     * @param array  the path of the collection from the root object
     * @param target the object that holds the collection
     */
    public int getIndex(String array, Object target) {
        var expected = expectedElements.get(array);
        if (expected != null) {
            return expected.indexes()[row];
        }
        var elements = arrayIndexes.computeIfAbsent(array, k -> new HashMap<>());
        var element = elements.get(row);
        if (element == null) {
            var prev = previousOf(elements);
            var defined = !rowValueIsEmpty;
            if (prev == null || prev.target() != target) {
                element = new Element(0, target, defined);
            } else if (rowValueIsTheSameAsPrevious || isBeforeFirstElement(prev)) {
                element = new Element(prev.index(), target, prev.defined() || defined);
            } else {
                element = new Element(prev.index() + 1, target, defined);
            }
            elements.put(row, element);
        }
        return element.index();
    }

    /**
     * Returns the index of the element of each collection that each line of the row defined.
     *
     * @return the indexes of the lines by the path of the collection from the root object, {@code -1} for a line that
     *         defined no element of it
     */
    Map<String, int[]> indexes() {
        var indexes = HashMap.<String, int[]>newHashMap(arrayIndexes.size());
        arrayIndexes.forEach((array, elements) -> {
            var lines = new int[elements.keySet().stream().mapToInt(Integer::intValue).max().orElse(-1) + 1];
            Arrays.fill(lines, -1);
            elements.forEach((line, element) -> lines[line] = element.index());
            indexes.put(array, lines);
        });
        expectedElements.forEach((array, elements) -> indexes.put(array, elements.indexes()));
        return indexes;
    }

    /** The element of the closest row before the current one that asked for an element of the collection. */
    private @Nullable Element previousOf(Map<Integer, Element> elements) {
        for (var line = row - 1; line >= 0; line--) {
            var element = elements.get(line);
            if (element != null) {
                return element;
            }
        }
        return null;
    }

    private static boolean isBeforeFirstElement(Element element) {
        return element.index() == 0 && !element.defined();
    }

    /**
     * The element of a collection that a row defines.
     *
     * @param index   the index of the element
     * @param target  the object that holds the collection
     * @param defined whether a row of the element has values
     */
    private record Element(int index, Object target, boolean defined) {
    }
}
