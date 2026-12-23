package org.openl.rules.testmethod.export;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.jspecify.annotations.Nullable;

import org.openl.rules.data.PrimaryKeyField;
import org.openl.rules.testmethod.ParameterWithValueDeclaration;
import org.openl.rules.testmethod.TestDescription;
import org.openl.rules.testmethod.TestUnitsResults;
import org.openl.util.ArrayElements;
import org.openl.util.ClassUtils;

class ParameterExport extends BaseParameterExport {

    ParameterExport(Styles styles) {
        super(styles);
    }

    @Override
    int doWrite(SXSSFSheet sheet,
                Cursor start,
                TestUnitsResults test,
                List<List<FieldDescriptor>> nonEmptyFields,
                Boolean skipEmptyParameters) {

        var cases = test.getTestSuite().getTests();
        var hasPrimaryKey = primaryKeyColumns(cases);
        var keys = mapKeys(cases);
        var lastColumn = getLastColumn(cases[0], nonEmptyFields, hasPrimaryKey, keys);
        var lowestRight = writeHeaderForFields(sheet, start, cases, nonEmptyFields, hasPrimaryKey, keys, lastColumn);
        var rowNum = lowestRight.rowNum() + 1;

        return writeValuesForFields(sheet, rowNum, cases, nonEmptyFields, hasPrimaryKey, keys, lastColumn);
    }

    private static boolean[] primaryKeyColumns(TestDescription[] cases) {
        var count = cases[0].getExecutionParams().length;
        var columns = new boolean[count];
        for (var i = 0; i < count; i++) {
            for (var testCase : cases) {
                var parameters = testCase.getExecutionParams();
                if (i < parameters.length && isHasPK(parameters[i])) {
                    columns[i] = true;
                    break;
                }
            }
        }
        return columns;
    }

    private Cursor writeHeaderForFields(SXSSFSheet sheet,
                                        Cursor start,
                                        TestDescription[] cases,
                                        List<List<FieldDescriptor>> nonEmptyFields,
                                        boolean[] hasPrimaryKey,
                                        List<@Nullable List<Object>> mapKeys,
                                        int lastColumn) {
        var tasks = new TreeSet<>(WriteTask.BY_POSITION);

        var rowNum = start.rowNum();
        var colNum = start.colNum();

        tasks.add(new WriteTask(new Cursor(rowNum, colNum++), "ID", styles.header));

        var params = cases[0].getExecutionParams();
        for (var i = 0; i < params.length; i++) {
            var param = params[i];
            var fields = nonEmptyFields.get(i);

            if (hasPrimaryKey[i]) {
                tasks.add(new WriteTask(new Cursor(rowNum, colNum++), param.getName() + "._PK_", styles.header));
            }
            var keys = mapKeys.get(i);
            if (keys != null) {
                colNum = addMapHeaderTasks(tasks, rowNum, colNum, param.getName(), keys, cases, i);
            } else if (fields == null || fields.isEmpty()) {
                tasks.add(new WriteTask(new Cursor(rowNum, colNum++), param.getName(), styles.header));
            } else {
                var prefix = param.getName() + ".";
                colNum = addHeaderTasks(tasks, new Cursor(rowNum, colNum), fields, prefix, param);
            }

        }

        return performWrite(sheet, start, tasks, lastColumn);
    }

    /**
     * A column for every key the map of a parameter carries in any of the cases, named by that key and by what
     * is held under it.
     *
     * <p>A key nothing is held under anywhere is named by the key alone: there is no value to take a type from.
     */
    private int addMapHeaderTasks(TreeSet<WriteTask> tasks,
                                  int rowNum,
                                  int colNum,
                                  String name,
                                  List<Object> keys,
                                  TestDescription[] cases,
                                  int paramNum) {
        for (Object key : keys) {
            var held = heldUnder(cases, paramNum, key);
            tasks.add(new WriteTask(new Cursor(rowNum, colNum++),
                    name + "[\"" + key + "\"]" + (held == null ? "" : ":" + held.getClass().getSimpleName()),
                    styles.header));
        }
        return colNum;
    }

    /**
     * The keys the map of the given parameter carries across all the cases, in the order they first appear, or
     * {@code null} where the parameter is not a map, or is one that no case put anything in.
     *
     * <p>The columns of a map are laid out once for the whole table. Taken from the first case alone, they would
     * be too few for a case that holds more, and that case's values would be written over the columns of the
     * parameter standing after it.
     *
     * <p>A map no case put anything in — including one nothing was given for at all — is written the way any
     * other value without fields is, under the name of the parameter alone. Laid out as a map it would take no
     * column at all, and the parameter would go unmentioned.
     */
    private static List<@Nullable List<Object>> mapKeys(TestDescription[] cases) {
        var count = cases[0].getExecutionParams().length;
        var keys = new ArrayList<@Nullable List<Object>>(count);
        for (var i = 0; i < count; i++) {
            keys.add(mapKeys(cases, i));
        }
        return keys;
    }

    /** @see #mapKeys(TestDescription[]) */
    private static @Nullable List<Object> mapKeys(TestDescription[] cases, int paramNum) {
        if (!ClassUtils.isAssignable(cases[0].getExecutionParams()[paramNum].getType().getInstanceClass(), Map.class)) {
            return null;
        }
        var keys = new LinkedHashSet<>();
        for (TestDescription one : cases) {
            if (mapOf(one, paramNum) instanceof Map<?, ?> map) {
                keys.addAll(map.keySet());
            }
        }
        return keys.isEmpty() ? null : List.copyOf(keys);
    }

    /**
     * The columns of a map held in a field, taken from the object at hand.
     *
     * <p>Unlike the map of a parameter, a map inside an object is laid out from the case being written rather
     * than from all of them, which is how this export has always drawn it: reaching a field means walking the
     * fields of every case, and the sheet has no place to keep what that walk found. Two cases whose maps carry
     * different keys are drawn one under the other all the same, which is the older shortcoming this export
     * carries; the map of a parameter no longer does.
     */
    private int addFieldMapHeaderTasks(TreeSet<WriteTask> tasks, int rowNum, int colNum, String name, Map<?, ?> map) {
        for (var entry : map.entrySet()) {
            var held = entry.getValue();
            tasks.add(new WriteTask(new Cursor(rowNum, colNum++),
                    name + "[\"" + entry.getKey() + "\"]" + (held == null ? "" : ":" + held.getClass().getSimpleName()),
                    styles.header));
        }
        return colNum;
    }

    /** @see #addFieldMapHeaderTasks */
    private int addFieldMapValueTasks(TreeSet<WriteTask> tasks, int rowNum, int colNum, Map<?, ?> map) {
        for (Object val : map.values()) {
            tasks.add(new WriteTask(new Cursor(rowNum, colNum++), val, styles.parameterValue));
        }
        return colNum;
    }

    /** What is held under the key by the first case that holds anything under it. */
    private static @Nullable Object heldUnder(TestDescription[] cases, int paramNum, Object key) {
        for (TestDescription one : cases) {
            if (mapOf(one, paramNum) instanceof Map<?, ?> map && map.get(key) != null) {
                return map.get(key);
            }
        }
        return null;
    }

    private static @Nullable Object mapOf(TestDescription one, int paramNum) {
        var params = one.getExecutionParams();
        return paramNum < params.length ? params[paramNum].getValue() : null;
    }

    private static boolean isHasPK(ParameterWithValueDeclaration param) {
        return param.getKeyField() instanceof PrimaryKeyField;
    }

    private int addHeaderTasks(TreeSet<WriteTask> tasks,
                               Cursor cursor,
                               List<FieldDescriptor> fields,
                               String prefix,
                               ParameterWithValueDeclaration param) {
        var colNum = cursor.colNum();
        var rowNum = cursor.rowNum();

        for (FieldDescriptor fieldDescriptor : fields) {
            var fieldName = fieldDescriptor.getField().getName();

            var width = fieldDescriptor.getLeafNodeCount();

            if (fieldDescriptor.getChildren() == null) {
                if (ClassUtils.isAssignable(fieldDescriptor.getField().getType().getInstanceClass(), Map.class)) {
                    var map = (Map<?, ?>) ExportUtils.fieldValue(param.getValue(), fieldDescriptor.getField());
                    if (map != null) {
                        colNum = addFieldMapHeaderTasks(tasks, rowNum, colNum, prefix + fieldName, map);
                        continue;
                    }
                }
                tasks.add(new WriteTask(new Cursor(rowNum, colNum), prefix + fieldName, styles.header));
            } else {
                addHeaderTasks(tasks,
                        new Cursor(rowNum, colNum),
                        fieldDescriptor.getChildren(),
                        prefix + fieldName + ".",
                        param);
            }

            colNum += width;
        }

        return colNum;
    }

    private int writeValuesForFields(Sheet sheet,
                                     int rowNum,
                                     TestDescription[] cases,
                                     List<List<FieldDescriptor>> nonEmptyFields,
                                     boolean[] hasPrimaryKey,
                                     List<@Nullable List<Object>> mapKeys,
                                     int lastColNum) {
        var colNum = FIRST_COLUMN;
        for (TestDescription description : cases) {
            var tasks = new TreeSet<>(WriteTask.BY_POSITION);

            // ID
            var maxHeight = getMaxHeight(description, nonEmptyFields);
            tasks.add(
                    new WriteTask(new Cursor(rowNum, colNum++), description.getId(), styles.parameterValue, maxHeight));

            var executionParams = description.getExecutionParams();
            for (var p = 0; p < executionParams.length; p++) {
                var parameter = executionParams[p];
                var value = parameter.getValue();
                if (value instanceof Collection<?> collection) {
                    value = collection.toArray();
                }

                if (hasPrimaryKey[p]) {
                    addPrimaryKeyTasks(tasks, rowNum, colNum++, parameter, nonEmptyFields.get(p), maxHeight);
                }

                var keys = mapKeys.get(p);
                if (keys != null) {
                    // Under the columns the whole table was laid out with: a key this case does not carry
                    // leaves its column empty rather than moving the values beside it.
                    colNum = addMapValueTasks(tasks, rowNum, colNum, (Map<?, ?>) value, keys);
                    continue;
                }

                var fields = nonEmptyFields.get(p);
                colNum = addParameterValueTasks(tasks, rowNum, colNum, value, fields, maxHeight,
                        writesListElementsInRows(parameter, fields));
            }

            var cursor = performWrite(sheet, new Cursor(rowNum, FIRST_COLUMN), tasks, lastColNum);

            rowNum = cursor.rowNum() + 1;
            colNum = FIRST_COLUMN;
        }

        return rowNum;
    }

    private int addMapValueTasks(TreeSet<WriteTask> tasks,
                                 int rowNum,
                                 int colNum,
                                 @Nullable Map<?, ?> map,
                                 List<Object> keys) {
        for (Object key : keys) {
            var val = map == null ? null : map.get(key);
            tasks.add(new WriteTask(new Cursor(rowNum, colNum++), val, styles.parameterValue));
        }
        return colNum;
    }

    private void addPrimaryKeyTasks(TreeSet<WriteTask> tasks,
                                    int rowNum,
                                    int colNum,
                                    ParameterWithValueDeclaration parameter,
                                    List<FieldDescriptor> fields,
                                    int maxHeight) {
        var value = parameter.getValue();
        var keyField = parameter.getKeyField();
        if (!isHasPK(parameter)) {
            tasks.add(new WriteTask(new Cursor(rowNum, colNum), null, styles.parameterAbsent, maxHeight));
            return;
        }
        Object id = ExportUtils.keyValue(value, keyField);
        if (id != null && id.getClass().isArray()) {
            var elements = value instanceof Collection<?> collection ? collection.toArray() : value;
            for (var i = 0; i < Array.getLength(id); i++) {
                var height = getRowHeight(ArrayElements.get(elements, i), fields);
                tasks.add(new WriteTask(new Cursor(rowNum, colNum), ArrayElements.get(id, i), styles.parameterValue, height));
                rowNum += height;
            }
        } else {
            tasks.add(new WriteTask(new Cursor(rowNum, colNum), id, styles.parameterValue, maxHeight));
        }
    }

    /** Writes a parameter's fields or its value and returns the column for the next parameter. */
    private int addParameterValueTasks(TreeSet<WriteTask> tasks,
                                       int rowNum,
                                       int colNum,
                                       Object value,
                                       List<FieldDescriptor> fields,
                                       int maxHeight,
                                       boolean writeElementsInRows) {
        if (fields == null || fields.isEmpty()) {
            if (writeElementsInRows) {
                for (var i = 0; i < Array.getLength(value); i++) {
                    tasks.add(new WriteTask(new Cursor(rowNum + i, colNum), ArrayElements.get(value, i), styles.parameterValue));
                }
            } else {
                tasks.add(new WriteTask(new Cursor(rowNum, colNum), value, styles.parameterValue, maxHeight));
            }
            colNum++;
        } else {
            // Actual fields
            addValueTasks(tasks, new Cursor(rowNum, colNum), fields, value, maxHeight);
            colNum += getFieldWidth(fields);
        }
        return colNum;
    }

    private void addValueTasks(TreeSet<WriteTask> tasks,
                               Cursor cursor,
                               List<FieldDescriptor> fields,
                               Object value,
                               int rowHeight) {
        var colNum = cursor.colNum();
        var rowNum = cursor.rowNum();

        if (value != null && value.getClass().isArray()) {
            addArrayValueTasks(tasks, rowNum, colNum, fields, value, rowHeight);
        } else {
            for (FieldDescriptor fieldDescriptor : fields) {
                Object fieldValue = ExportUtils.fieldValue(value, fieldDescriptor.getField());
                List<FieldDescriptor> children = fieldDescriptor.getChildren();
                if (fieldValue instanceof Map<?, ?> map) {
                    colNum = addFieldMapValueTasks(tasks, rowNum, colNum, map);
                    continue;
                } else if (fieldValue instanceof Collection<?> collection) {
                    fieldValue = collection.toArray();
                }
                if (children == null) {
                    tasks.add(new WriteTask(new Cursor(rowNum, colNum), fieldValue, styles.parameterValue, rowHeight));
                } else {
                    addValueTasks(tasks, new Cursor(rowNum, colNum), children, fieldValue, rowHeight);
                }

                colNum += fieldDescriptor.getLeafNodeCount();
            }
        }
    }

    /**
     * Adds the tasks that write the elements of an array one under another. The last element takes the rest of the
     * row height.
     */
    private void addArrayValueTasks(TreeSet<WriteTask> tasks,
                                    int rowNum,
                                    int colNum,
                                    List<FieldDescriptor> fields,
                                    Object value,
                                    int rowHeight) {
        var count = Array.getLength(value);
        var heightLeft = rowHeight;
        for (var i = 0; i < count; i++) {
            Object elem = ArrayElements.get(value, i);
            var height = getRowHeight(elem, fields);
            if (i < count - 1) {
                addValueTasks(tasks, new Cursor(rowNum, colNum), fields, elem, height);
                heightLeft -= height;
            } else {
                addValueTasks(tasks, new Cursor(rowNum, colNum), fields, elem, heightLeft);
            }
            rowNum += height;
        }
    }

    private int getRowHeight(Object value, List<FieldDescriptor> fields) {
        if (value == null || fields == null || fields.isEmpty()) {
            return 1;
        }

        if (value instanceof Collection<?> collection) {
            value = collection.toArray();
        }

        if (value.getClass().isArray()) {
            var count = Array.getLength(value);
            var height = 0;
            for (var i = 0; i < count; i++) {
                height += getRowHeight(ArrayElements.get(value, i), fields);
            }
            return height == 0 ? 1 : height;
        }

        var maxSize = 1;
        for (FieldDescriptor fieldDescriptor : fields) {
            var size = fieldDescriptor.getMaxArraySize(value);
            if (size > maxSize) {
                maxSize = size;
            }
        }
        return maxSize;
    }

    private int getFieldWidth(List<FieldDescriptor> fields) {
        var colNum = 0;
        for (FieldDescriptor fieldDescriptor : fields) {
            colNum += fieldDescriptor.getLeafNodeCount();
        }

        return colNum == 0 ? 1 : colNum;

    }

    private int getMaxHeight(TestDescription description, List<List<FieldDescriptor>> nonEmptyFields) {
        var maxHeight = 1;
        var executionParams = description.getExecutionParams();
        for (var i = 0; i < executionParams.length; i++) {
            var param = executionParams[i];
            var fields = nonEmptyFields.get(i);

            var rowHeight = writesListElementsInRows(param, fields)
                    ? ((Collection<?>) param.getValue()).size()
                    : getRowHeight(param.getValue(), fields);
            if (rowHeight > maxHeight) {
                maxHeight = rowHeight;
            }
        }
        return maxHeight;
    }

    /** A declared collection parameter lists its simple elements by row; an inferred collection stays compact. */
    private static boolean writesListElementsInRows(ParameterWithValueDeclaration parameter,
                                                     List<FieldDescriptor> fields) {
        return (fields == null || fields.isEmpty())
                && parameter.getValue() instanceof Collection<?>
                && parameter.getType().getInstanceClass().isInterface();
    }

    private static int getLastColumn(TestDescription first,
                                     List<List<FieldDescriptor>> nonEmptyFields,
                                     boolean[] hasPrimaryKey,
                                     List<@Nullable List<Object>> mapKeys) {
        var lastColumn = FIRST_COLUMN; // ID column
        var params = first.getExecutionParams();
        for (var i = 0; i < params.length; i++) {
            if (hasPrimaryKey[i]) {
                lastColumn++; // _PK_ column
            }
            var keys = mapKeys.get(i);
            var fields = nonEmptyFields.get(i);
            if (keys != null) {
                // A column per key of the map, as the header lays them out.
                lastColumn += keys.size();
            } else if (fields == null || fields.isEmpty()) {
                // Simple type
                lastColumn++;
            } else {
                for (FieldDescriptor field : fields) {
                    lastColumn += field.getLeafNodeCount();
                }
            }
        }
        return lastColumn;
    }
}
