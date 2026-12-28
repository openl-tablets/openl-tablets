/*
 * Created on Oct 23, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.rules.data;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import org.jspecify.annotations.Nullable;

import org.openl.OpenL;
import org.openl.binding.IBindingContext;
import org.openl.rules.OpenlToolAdaptor;
import org.openl.rules.binding.RuleRowHelper;
import org.openl.rules.lang.xls.types.DatatypeOpenField;
import org.openl.rules.table.ILogicalTable;
import org.openl.rules.table.LogicalTableHelper;
import org.openl.rules.testmethod.TestMethodHelper;
import org.openl.syntax.impl.IdentifierNode;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.vm.IRuntimeEnv;

/**
 * @author snshor
 */
public class ColumnDescriptor {

    static final Object PREV_RES_EMPTY = new Object();

    @Getter(AccessLevel.PROTECTED)
    private final IOpenField field;
    @Getter
    private final String displayName;
    private final OpenL openl;
    @Getter
    private final boolean valuesAnArray;
    @Getter
    @Setter
    private boolean supportMultirows;
    /**
     * The paths from the root object of the collections the column names without an index, the outer collection first:
     * {@code policies} and {@code policies.drivers} for {@code policies.drivers.name}.
     */
    @Getter(AccessLevel.PACKAGE)
    private final List<String> elementCollections;

    /**
     * Flag indicating that current column descriptor is a constructor.<br>
     * See {@link DataTableBindHelper#CONSTRUCTOR_FIELD}.
     */
    @Getter
    private final boolean constructor;

    /** The row of each key of the column, built once, when a key is first looked up in it. */
    private final AtomicReference<@Nullable Map<String, Integer>> uniqueIndex = new AtomicReference<>();
    @Getter
    private final IdentifierNode[] fieldChainTokens;
    @Getter
    @Setter
    private ColumnGroupKey groupKey;
    @Getter
    private final int columnIdx;
    @Getter
    private final boolean primaryKey; // true if current descriptor is PK

    public ColumnDescriptor(@Nullable IOpenField field,
                            String displayName,
                            OpenL openl,
                            boolean constructor,
                            IdentifierNode[] fieldChainTokens,
                            int columnIdx,
                            boolean primaryKey) {
        this.field = field;
        this.displayName = displayName;
        this.openl = openl;
        this.constructor = constructor;
        this.fieldChainTokens = fieldChainTokens;
        this.primaryKey = primaryKey;
        this.columnIdx = columnIdx;
        if (field == null) {
            this.valuesAnArray = false;
            this.elementCollections = List.of();
        } else {
            this.valuesAnArray = isValuesAnArray(field.getType());
            this.elementCollections = collectionsWithoutIndex(field);
            this.supportMultirows = !elementCollections.isEmpty();
        }
    }

    /**
     * Returns the fields of the path of the column, one for each name of the path, as the binding of the column resolved
     * them. A column without a field has none.
     */
    public IOpenField[] getPathFields() {
        if (field instanceof FieldChain chain) {
            return chain.getFields();
        }
        return field == null ? new IOpenField[0] : new IOpenField[]{field};
    }

    /**
     * Whether the column gives a field of the elements of one collection named without an index, such as
     * {@code drivers.name} or {@code policy[0].drivers.name}: the lines of a record give the elements.
     *
     * <p>Unlike {@link #isSupportMultirows()}, it is not passed on to the columns before such a column. A path with
     * two collections without an index, such as {@code policies.drivers.name}, gives no such field.
     */
    public boolean isElementField() {
        return elementCollections.size() == 1;
    }

    /** Whether the column of a Test table gives the expected result or the expected error. */
    public boolean isExpected() {
        return field != null && (field.getName().startsWith(TestMethodHelper.EXPECTED_RESULT_NAME)
                || field.getName().startsWith(TestMethodHelper.EXPECTED_ERROR));
    }

    /** Whether the column gives the expected result of each element of a collection it names without an index. */
    public boolean isExpectedElements() {
        return !elementCollections.isEmpty() && isExpected();
    }

    protected IRuntimeEnv getRuntimeEnv() {
        return openl.getVm().getRuntimeEnv();
    }

    /**
     * Checks if type values are represented as array of elements.
     *
     * @param paramType Parameter type.
     * @return true if paramType represents array
     */
    protected static boolean isValuesAnArray(IOpenClass paramType) {
        return paramType.isAggregate();
    }

    private static List<String> collectionsWithoutIndex(IOpenField field) {
        if (field instanceof FieldChain fieldChain) {
            return Arrays.stream(fieldChain.getFields())
                    .filter(CollectionElementWithMultiRowField.class::isInstance)
                    .map(collection -> ((CollectionElementWithMultiRowField) collection).getFieldPathFromRoot())
                    .toList();
        }
        return List.of();
    }

    public ColumnGroupKey buildGroupKey() {
        if (field instanceof FieldChain chain) {
            var fields = chain.getFields().length;
            if (isPrimaryKey() && chain
                    .getFields()[fields - 1] instanceof CollectionElementWithMultiRowField) {
                fields += 1;
            } else if (valuesAnArray) {
                return new ColumnGroupKey(fields, field.getName(), true);
            }
            return new ColumnGroupKey(fields - 1, fields > 1 ? field.getName() : "this", primaryKey);
        }
        return ColumnGroupKey.DEFAULT;
    }

    public Object getColumnValue(Object target) {
        return field == null ? target : field.get(target, getRuntimeEnv());
    }

    /**
     * Method is using to load data. Is used when data table is represents <b>AS</b> a constructor (see
     * {@link #isConstructor()}).
     */
    public Object getLiteral(IOpenClass paramType,
                             ILogicalTable valuesTable,
                             OpenlToolAdaptor ota) {

        var isValuesAnArray = isValuesAnArray(paramType);
        valuesTable = LogicalTableHelper.make1ColumnTable(valuesTable);

        if (isValuesAnArray) {
            var aggregateType = paramType;
            paramType = aggregateType.getAggregateInfo().getComponentType(paramType);
            if (valuesTable.getHeight() == 1 && valuesTable.getWidth() == 1) {
                return RuleRowHelper.loadCommaSeparatedParam(aggregateType,
                        paramType,
                        valuesTable,
                        ota);
            }
            return loadMultiRowArray(valuesTable, ota, paramType, aggregateType);
        }
        return getSingleValue(valuesTable, ota, paramType);
    }

    public String getName() {
        return field == null ? "this" : field.getName();
    }

    public @Nullable IOpenClass getType() {
        return field == null ? null : field.getType();
    }

    /**
     * The row of each key of the column.
     *
     * <p>The first call builds the index and reports a key repeated in the column to the binding context. The calls
     * after it give the same index without building it again.
     */
    public Map<String, Integer> getUniqueIndex(ITable table, int idx, IBindingContext cxt) {
        var index = uniqueIndex.get();
        if (index == null) {
            synchronized (this) {
                // A call that waited for the first one takes the index that call built
                index = uniqueIndex.get();
                if (index == null) {
                    index = table.makeUniqueIndex(idx, cxt);
                    uniqueIndex.set(index);
                }
            }
        }
        return index;
    }

    /** The row of each key of the column, or {@code null} while nothing has looked a key up in it. */
    @Nullable Map<String, Integer> getBuiltUniqueIndex() {
        return uniqueIndex.get();
    }

    /**
     * Method is using to load data. Is used when data table is represents as <b>NOT</b> a constructor (see
     * {@link #isConstructor()}). Support loading single value, array of values.
     */
    public Object populateLiteral(Object literal,
                                  ILogicalTable valuesTable,
                                  OpenlToolAdaptor toolAdapter,
                                  IRuntimeEnv env, boolean allowsNullObject) {

        if (field == null) {
            /*
             * field == null, in this case don`t do anything. The appropriate information why it is null would have been
             * processed during prepDaring column descriptor. See {@link DataTableBindHelper#makeDescriptors}.
             */
            return literal;
        }
        var aggregateType = field.getType();
        var paramType = aggregateType;

        if (valuesAnArray) {
            paramType = paramType.getAggregateInfo().getComponentType(paramType);
        }

        valuesTable = LogicalTableHelper.make1ColumnTable(valuesTable);

        env.pushThis(literal);
        // a field of an array element replaces the array, so the target is the one the environment holds at the end
        Object target;
        try {
            if (supportMultirows) {
                processWithMultiRowsSupport(literal, valuesTable, toolAdapter, env, aggregateType, paramType);
            } else {
                Object res;
                if (valuesAnArray) {
                    res = getArrayValues(valuesTable, toolAdapter, aggregateType, paramType);
                } else {
                    var sourceGrid = valuesTable.getSource().getSubtable(0, 0, 1, 1);
                    var logicalTable = LogicalTableHelper.logicalTable(sourceGrid).getSubtable(0, 0, 1, 1);
                    res = getSingleValue(logicalTable, toolAdapter, paramType);
                }
                if (res != null) {
                    field.set(literal, res, env);
                } else if (allowsNullObject) {
                    field.set(literal, paramType.nullObject(), env);
                }
            }
        } finally {
            target = env.popThis();
        }
        return target;
    }

    public void setFieldValue(Object literal, @Nullable Object res, IRuntimeEnv env) {
        if (field == null) {
            return;
        }
        if (res != null) {
            field.set(literal, res, env);
        } else {
            field.get(literal, env); // Do not delete this line!!!
        }
    }

    /** Sets the expected value of the field. Without a value, the field expects none, not its default value. */
    void setExpectedValue(Object literal, @Nullable Object value, IRuntimeEnv env) {
        field.set(literal, value == null ? field.getType().nullObject() : value, env);
    }

    public @Nullable Object getFieldValue(Object literal, IRuntimeEnv env) {
        return field != null ? field.get(literal, env) : null;
    }

    private void processWithMultiRowsSupport(Object literal,
                                             ILogicalTable valuesTable,
                                             OpenlToolAdaptor toolAdapter,
                                             IRuntimeEnv env,
                                             IOpenClass aggregateType,
                                             IOpenClass paramType) {

        var datatypeArrayMultiRowElementContext =
                (DatatypeArrayMultiRowElementContext) env.getLocalFrame()[0];
        var prevRes = PREV_RES_EMPTY;
        for (var i = 0; i < valuesTable.getSource().getHeight(); i++) {
            datatypeArrayMultiRowElementContext.setRow(i);
            Object res;
            var logicalTable = LogicalTableHelper
                    .logicalTable(valuesTable.getSource().getSubtable(0, i, 1, i + 1))
                    .getSubtable(0, 0, 1, 1);
            var isSame = false;
            if (valuesAnArray) {
                res = getArrayValues(logicalTable, toolAdapter, aggregateType, paramType);
                if (prevRes != null && prevRes.getClass().isArray()) {
                    isSame = isSameArrayValue(res, prevRes);
                    datatypeArrayMultiRowElementContext.setRowValueIsTheSameAsPrevious(isSame);
                } else {
                    datatypeArrayMultiRowElementContext.setRowValueIsTheSameAsPrevious(false);
                }
            } else {
                res = getSingleValue(logicalTable, toolAdapter, paramType);
                isSame = isSameSingleValueAllowsNull(res, prevRes);
                datatypeArrayMultiRowElementContext.setRowValueIsTheSameAsPrevious(isSame);
            }
            if (isSame) {
                res = prevRes;
            }
            if (res != null || PREV_RES_EMPTY == prevRes) {
                field.set(literal, res, env);
            } else {
                field.get(literal, env); // Do not delete this line!!!
            }
            prevRes = res;
        }
    }

    Object parseCellValue(ILogicalTable valuesTable, OpenlToolAdaptor toolAdapter) {
        var aggregateType = field.getType();
        var paramType = aggregateType;

        if (valuesAnArray) {
            paramType = paramType.getAggregateInfo().getComponentType(paramType);
        }

        return valuesAnArray ? getArrayValues(valuesTable, toolAdapter, aggregateType, paramType)
                : getSingleValue(valuesTable, toolAdapter, paramType);
    }

    boolean isSameValue(Object res, Object prevRes) {
        return valuesAnArray ? isSameArrayValue(res, prevRes) : isSameSingleValue(res, prevRes);
    }

    private static boolean isSameArrayValue(@Nullable Object res, @Nullable Object prevRes) {
        return prevRes != PREV_RES_EMPTY && (sizeOf(res) == 0 || Objects.deepEquals(prevRes, res));
    }

    /**
     * Returns the number of the values of an array or a collection. A missing value has none.
     */
    static int sizeOf(@Nullable Object values) {
        if (values == null) {
            return 0;
        }
        if (values instanceof Collection<?> collection) {
            return collection.size();
        }
        return Array.getLength(values);
    }

    private boolean isSameSingleValue(Object res, Object prevRes) {
        return isSameSingleValueAllowsNull(res, prevRes) || (prevRes != PREV_RES_EMPTY && res == null);
    }

    private static boolean isSameSingleValueAllowsNull(Object res, Object prevRes) {
        return (prevRes == null && res == null) || (prevRes != null && prevRes.equals(res));
    }

    public boolean isReference() {
        return false;
    }

    private Object getArrayValues(ILogicalTable valuesTable,
                                  OpenlToolAdaptor ota,
                                  IOpenClass aggregateType,
                                  IOpenClass paramType) {

        if (valuesTable.getHeight() == 1 && valuesTable.getWidth() == 1) {
            return RuleRowHelper.loadCommaSeparatedParam(aggregateType, paramType, valuesTable.getRow(0), ota);
        }

        return loadMultiRowArray(valuesTable, ota, paramType, aggregateType);
    }

    private Object getSingleValue(ILogicalTable logicalTable,
                                  OpenlToolAdaptor toolAdapter,
                                  IOpenClass paramType) {
        return RuleRowHelper.loadSingleParam(paramType, logicalTable, toolAdapter);
    }

    private Object loadMultiRowArray(ILogicalTable logicalTable,
                                     OpenlToolAdaptor openlAdaptor,
                                     IOpenClass paramType,
                                     IOpenClass aggregateType) {

        // get height of table without empty cells at the end
        //
        var valuesTableHeight = RuleRowHelper.calculateHeight(logicalTable);
        var values = new ArrayList<>(valuesTableHeight);

        for (var i = 0; i < valuesTableHeight; i++) {
            var res = getSingleValue(logicalTable.getRow(i), openlAdaptor, paramType);

            // Change request: null value cells should be loaded into array as a
            // null value elements.
            //
            if (res == null) {
                res = paramType.nullObject();
            }

            values.add(res);
        }

        return RuleRowHelper.makeAggregate(aggregateType, paramType, values);
    }

    boolean isDeclaredClassSupportMultirow() {
        var targetField = getTargetField();
        if (!(targetField instanceof DatatypeOpenField)) {
            return true;
        }
        var declaredClass = targetField.getDeclaringClass();

        for (IOpenField declaredField : declaredClass.getFields()) {
            var fieldType = declaredField.getType();
            if (fieldType.isAggregate()) {
                return true;
            }
        }
        return false;
    }

    private IOpenField getTargetField() {
        if (!(field instanceof FieldChain fieldChain)) {
            return null;
        }
        var fields = fieldChain.getFields();
        if (fields.length == 0) {
            return null;
        }
        return fields[fields.length - 1];
    }

    public static final class ColumnGroupKey implements Comparable<ColumnGroupKey> {

        private static final ColumnGroupKey DEFAULT = new ColumnGroupKey(0, "this", false);

        private final int level;
        private final String path;

        public ColumnGroupKey(int level, String path, boolean pk) {
            this.level = level;
            if (pk) {
                this.path = path;
            } else {
                var sep = path.lastIndexOf('.');
                this.path = sep > 0 ? path.substring(0, sep).intern() : path;
            }
        }

        @Override
        public int compareTo(ColumnGroupKey o) {
            var i = Integer.compare(level, o.level);
            if (i != 0) {
                return i;
            }
            return path.compareTo(o.path);
        }

        /**
         * Checks whether the columns of the other group define the object of this group or an object nested in it.
         */
        boolean contains(ColumnGroupKey other) {
            var nested = other.level > level && other.path.startsWith(path + ".");
            return nested || equals(other);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (o == null || getClass() != o.getClass()) {
                return false;
            }
            var key = (ColumnGroupKey) o;
            return level == key.level && Objects.equals(path, key.path);
        }

        @Override
        public int hashCode() {
            return Objects.hash(level, path);
        }
    }
}
