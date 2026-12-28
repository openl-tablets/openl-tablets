package org.openl.rules.data;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import org.openl.rules.table.GridTableUtils;
import org.openl.rules.table.IGridTable;
import org.openl.types.IOpenField;
import org.openl.util.StringUtils;
import org.openl.vm.IRuntimeEnv;

/**
 * Tells which element of a collection each line of a test case expects, for the columns of the expected result that
 * name a collection without an index, such as {@code _res_.vehicles.make}.
 *
 * <p>Each line is an element, even with the values of the line above or without values. The blank lines after the last
 * value expect no element.
 *
 * <p>An element takes several lines in these cases:
 * <ul>
 * <li>A cell of the element is merged over the lines, and its other cells are blank there.</li>
 * <li>The element has a column of an array field, and its other columns are blank or merged.</li>
 * <li>The element has a collection of its own, and its columns are blank, merged or equal to the line above.</li>
 * <li>The key column {@code _PK_} of the element is blank, merged or equal to the line above.</li>
 * </ul>
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class ExpectedElements {

    private final List<Column> columns;
    private final int height;
    private final Map<String, Lines> linesByCollection = new HashMap<>();

    /**
     * Reads the elements of each collection the columns name.
     *
     * @return the lines of the elements by the path of the collection from the root object
     */
    static Map<String, Lines> read(List<Column> columns) {
        var height = columns.stream().mapToInt(column -> column.cells().getHeight()).max().orElse(0);
        var elements = new ExpectedElements(columns, height);
        for (var column : columns) {
            for (var depth = 0; depth < column.collections().size(); depth++) {
                elements.readCollection(column.collections(), depth);
            }
        }
        return elements.linesByCollection;
    }

    /**
     * Drops the default elements of the collections in which a test case expects no element. A collection of an object
     * the test case does not expect stays as it is.
     */
    static void clearCollectionsWithoutElements(List<Column> columns,
                                                Object literal,
                                                DatatypeArrayMultiRowElementContext context,
                                                IRuntimeEnv env) {
        var cleared = new HashSet<String>();
        for (var column : columns) {
            var fields = column.descriptor().getPathFields();
            for (var position = 0; position < fields.length; position++) {
                if (fields[position] instanceof CollectionElementWithMultiRowField collection
                        && cleared.add(collection.getFieldPathFromRoot())) {
                    for (var line : linesWithoutElements(collection, column.collections(), context)) {
                        context.setRow(line);
                        clearCollection(literal, fields, position, env);
                    }
                }
            }
        }
    }

    /** The lines on which an element of the outer collection, or the test case without one, starts with no element. */
    private static int[] linesWithoutElements(CollectionElementWithMultiRowField collection,
                                              List<String> path,
                                              DatatypeArrayMultiRowElementContext context) {
        var indexes = context.getExpectedElements(collection.getFieldPathFromRoot()).indexes();
        var depth = path.indexOf(collection.getFieldPathFromRoot());
        var outer = depth == 0 ? Lines.ofOneElement(indexes.length) : context.getExpectedElements(path.get(depth - 1));
        return IntStream.range(0, indexes.length).filter(line -> outer.starts()[line] && indexes[line] < 0).toArray();
    }

    private static void clearCollection(Object literal, IOpenField[] fields, int position, IRuntimeEnv env) {
        var owner = literal;
        for (var i = 0; i < position && owner != null; i++) {
            owner = fields[i].get(owner, env);
        }
        if (owner != null) {
            ((CollectionElementWithMultiRowField) fields[position]).getField().set(owner, null, env);
        }
    }

    private void readCollection(List<String> path, int depth) {
        var collection = path.get(depth);
        if (linesByCollection.containsKey(collection)) {
            return;
        }
        var members = Members.of(columns, collection);
        var outer = depth == 0 ? Lines.ofOneElement(height) : linesByCollection.get(path.get(depth - 1));
        var lines = Lines.withoutElements(height);
        for (var first = 0; first < height; first++) {
            if (outer.starts()[first]) {
                readElements(members, first, outer.endOf(first), lines);
            }
        }
        linesByCollection.put(collection, lines);
    }

    /** Reads the elements in the lines of one outer element. */
    private static void readElements(Members members, int first, int end, Lines lines) {
        var last = end - 1;
        while (last >= first && members.isBlank(last)) {
            last--;
        }
        var index = -1;
        var start = first;
        for (var line = first; line <= last; line++) {
            if (line == first || !members.continues(line, start)) {
                index++;
                start = line;
                lines.starts()[line] = true;
            }
            lines.indexes()[line] = index;
        }
    }

    /**
     * A column of the expected result.
     *
     * @param cells          the lines of the values of the column in the test case
     * @param elementPerCell whether each cell under a merged title is an element
     */
    record Column(ColumnDescriptor descriptor, IGridTable cells, boolean elementPerCell) {

        List<String> collections() {
            return descriptor.getElementCollections();
        }

        boolean isBlank(int line) {
            for (var column = 0; line < cells.getHeight() && column < cells.getWidth(); column++) {
                if (StringUtils.isNotBlank(textOf(column, line))) {
                    return false;
                }
            }
            return true;
        }

        /** Whether the line continues a merged cell with a value. */
        boolean isMerged(int line) {
            if (line >= cells.getHeight() || isBlank(line)) {
                return false;
            }
            for (var column = 0; column < cells.getWidth(); column++) {
                if (!GridTableUtils.isSameMergedCell(cells.getCell(column, line), cells.getCell(column, line - 1))) {
                    return false;
                }
            }
            return true;
        }

        /** Whether the line has no value of its own: its cells are blank or continue a merged cell. */
        boolean isContinued(int line) {
            return isBlank(line) || isMerged(line);
        }

        /** Whether the line repeats the last value of the element that starts on the given line. */
        boolean isRepeated(int line, int start) {
            for (var previous = line - 1; previous >= start; previous--) {
                if (!isBlank(previous)) {
                    return hasSameTexts(line, previous);
                }
            }
            return false;
        }

        private boolean hasSameTexts(int line, int previous) {
            for (var column = 0; column < cells.getWidth(); column++) {
                if (!textOf(column, line).equals(textOf(column, previous))) {
                    return false;
                }
            }
            return true;
        }

        private String textOf(int column, int line) {
            return StringUtils.trimToEmpty(cells.getCell(column, line).getTopLeftCellFromRegion().getStringValue());
        }
    }

    /**
     * The columns of the elements of a collection.
     *
     * @param all             every column of the elements, those of the collections in them included
     * @param keys            the columns that tell the elements apart when an element can take several lines
     * @param repeatContinues whether a line that repeats the keys of the line above belongs to the same element
     * @param elementPerCell  whether each cell under a merged title is an element
     */
    private record Members(List<Column> all, List<Column> keys, boolean repeatContinues, boolean elementPerCell) {

        static Members of(List<Column> columns, String collection) {
            var all = columns.stream().filter(column -> column.collections().contains(collection)).toList();
            var own = all.stream().filter(column -> column.collections().getLast().equals(collection)).toList();
            var nested = own.size() < all.size();
            var primaryKey = own.stream().filter(column -> column.descriptor().isPrimaryKey()).toList();
            return new Members(all,
                    primaryKey.isEmpty() ? keysOf(own, nested) : primaryKey,
                    nested || !primaryKey.isEmpty(),
                    own.stream().anyMatch(Column::elementPerCell));
        }

        private static List<Column> keysOf(List<Column> own, boolean nested) {
            var single = own.stream().filter(column -> !column.descriptor().isValuesAnArray()).toList();
            if (nested) {
                return single.isEmpty() ? own : single;
            }
            return single.size() < own.size() ? single : List.of();
        }

        boolean isBlank(int line) {
            return all.stream().allMatch(column -> column.isBlank(line));
        }

        /** Whether the line belongs to the element that starts on the given line above it. */
        boolean continues(int line, int start) {
            if (elementPerCell) {
                return false;
            }
            if (keys.isEmpty()) {
                return all.stream().anyMatch(column -> column.isMerged(line))
                        && all.stream().allMatch(column -> column.isContinued(line));
            }
            return keys.stream()
                    .allMatch(key -> key.isContinued(line) || repeatContinues && key.isRepeated(line, start));
        }
    }

    /**
     * The elements of a collection in the lines of a test case.
     *
     * @param indexes the index of the element of each line, {@code -1} for a line without an element
     * @param starts  whether an element starts on the line
     */
    // The arrays are filled while the lines are read, and the record is never compared.
    @SuppressWarnings("java:S6218")
    record Lines(int[] indexes, boolean[] starts) {

        private static Lines withoutElements(int height) {
            var indexes = new int[height];
            Arrays.fill(indexes, -1);
            return new Lines(indexes, new boolean[height]);
        }

        private static Lines ofOneElement(int height) {
            var starts = new boolean[height];
            if (height > 0) {
                starts[0] = true;
            }
            return new Lines(new int[height], starts);
        }

        /** The line after the last one of the element that starts on the given line. */
        private int endOf(int start) {
            var end = start + 1;
            while (end < indexes.length && !starts[end] && indexes[end] >= 0) {
                end++;
            }
            return end;
        }
    }
}
