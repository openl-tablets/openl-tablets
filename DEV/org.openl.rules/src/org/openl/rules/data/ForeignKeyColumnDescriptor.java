package org.openl.rules.data;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

import lombok.Getter;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;

import org.openl.OpenL;
import org.openl.binding.IBindingContext;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.domain.EnumDomain;
import org.openl.rules.binding.RuleRowHelper;
import org.openl.rules.convertor.IObjectToDataConvertor;
import org.openl.rules.convertor.ObjectToDataConvertorFactory;
import org.openl.rules.helpers.ArraySplitter;
import org.openl.rules.table.CellKey;
import org.openl.rules.table.GridTableUtils;
import org.openl.rules.table.ICell;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.ILogicalTable;
import org.openl.rules.table.LogicalTableHelper;
import org.openl.rules.table.openl.GridCellSourceCodeModule;
import org.openl.rules.vm.SimpleRulesVM;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.syntax.exception.SyntaxNodeExceptionUtils;
import org.openl.syntax.impl.IdentifierNode;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.impl.DomainOpenClass;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.ArrayElements;
import org.openl.util.ClassUtils;
import org.openl.util.CollectionUtils;
import org.openl.util.MessageUtils;
import org.openl.vm.IRuntimeEnv;

/**
 * Handles column descriptors that are represented as foreign keys to data from other tables.
 *
 * @author DLiauchuk
 */
public class ForeignKeyColumnDescriptor extends ColumnDescriptor {

    @Getter
    private final IdentifierNode foreignKeyTable;
    private final IdentifierNode[] foreignKeyTableAccessorChainTokens;
    @Getter
    private final IdentifierNode foreignKey;
    private String[] foreignKeyColumnChainTokens = {};

    @Getter
    private final CellKey foreignKeyCellCoordinate;

    // The descriptor keeps the field and the foreign key parts the column header is parsed into.
    @SuppressWarnings("java:S107")
    public ForeignKeyColumnDescriptor(IOpenField field,
                                      IdentifierNode foreignKeyTable,
                                      IdentifierNode foreignKey,
                                      IdentifierNode[] foreignKeyTableAccessorChainTokens,
                                      ICell foreignKeyCell,
                                      String displayName,
                                      OpenL openl,
                                      boolean constructor,
                                      IdentifierNode[] fieldChainTokens,
                                      int columnNum) {

        super(field, displayName, openl, constructor, fieldChainTokens, columnNum, false);

        this.foreignKeyTable = foreignKeyTable;
        this.foreignKey = foreignKey;
        this.foreignKeyTableAccessorChainTokens = foreignKeyTableAccessorChainTokens;
        this.foreignKeyCellCoordinate = CellKey.CellKeyFactory.getCellKey(foreignKeyCell.getAbsoluteColumn(),
                foreignKeyCell.getAbsoluteRow());
    }

    /**
     * Gets the value as <code>String</code> from the cell. If there is no value, returns <code>NULL</code>.
     */
    private String getCellStringValue(ILogicalTable cellTable) {

        var value = cellTable.getSource().getCell(0, 0).getStringValue();

        if (value != null) {
            value = value.trim();
        }

        return value;
    }

    /**
     * Goes through the values as foreign keys, finds all info about this objects in foreign table and puts it to array.
     * Can process array value presented as comma separated elements.
     *
     * @param valuesTable     Logical table representing array values for current table.
     * @param foreignTable    Foreign table with stored info about dependent values.
     * @param foreignKeyIndex index of the foreign key column
     * @return foreign key values
     */
    private ArrayList<Object> getArrayValuesByForeignKey(ILogicalTable valuesTable,
                                                         IBindingContext bindingContext,
                                                         ITable foreignTable,
                                                         int foreignKeyIndex,
                                                         IdentifierNode[] foreignKeyTableAccessorChainTokens) throws SyntaxNodeException {

        var valuesHeight = valuesTable.getHeight();

        var values = new ArrayList<>(valuesHeight);

        if (valuesHeight == 1) {
            // load array of values as comma separated parameters
            var src = valuesTable.getSource().getCell(0, 0).getStringValue();
            if (src != null) {
                addValuesOfKeys(values,
                        ArraySplitter.split(src),
                        valuesTable,
                        bindingContext,
                        foreignTable,
                        foreignKeyIndex,
                        foreignKeyTableAccessorChainTokens);
            }
        } else {
            for (var i = 0; i < valuesHeight; i++) {
                // we take the appropriate cell for the current value.
                addValueOfRow(values,
                        valuesTable.getRow(i),
                        bindingContext,
                        foreignTable,
                        foreignKeyIndex,
                        foreignKeyTableAccessorChainTokens);
            }
        }

        return values;
    }

    /**
     * Adds the values the comma separated keys of a cell refer to.
     */
    private void addValuesOfKeys(ArrayList<Object> values,
                                 String[] tokens,
                                 ILogicalTable valuesTable,
                                 IBindingContext bindingContext,
                                 ITable foreignTable,
                                 int foreignKeyIndex,
                                 IdentifierNode[] foreignKeyTableAccessorChainTokens) throws SyntaxNodeException {
        for (String token : tokens) {
            // an empty key between commas refers to nothing, as an empty row does
            var res = token == null ? null : getValueByForeignKeyIndex(bindingContext,
                    foreignTable,
                    foreignKeyIndex,
                    foreignKeyTableAccessorChainTokens,
                    valuesTable,
                    token);

            addResValues(values, res);
        }
    }

    /**
     * Adds the value the key of a row refers to, or {@code null} for an empty row.
     */
    private void addValueOfRow(ArrayList<Object> values,
                               ILogicalTable valueTable,
                               IBindingContext bindingContext,
                               ITable foreignTable,
                               int foreignKeyIndex,
                               IdentifierNode[] foreignKeyTableAccessorChainTokens) throws SyntaxNodeException {
        var value = getCellStringValue(valueTable);
        if (value == null || value.isEmpty()) {
            values.add(null);
            return;
        }
        var res = getValueByForeignKeyIndex(bindingContext,
                foreignTable,
                foreignKeyIndex,
                foreignKeyTableAccessorChainTokens,
                valueTable,
                value);

        addResValues(values, res);
    }

    private void addResValues(ArrayList<Object> values, Object res) {
        if (res != null && res.getClass().isArray()) {
            for (var i = 0; i < Array.getLength(res); i++) {
                values.add(ArrayElements.get(res, i));
            }
        } else {
            values.add(res);
        }
    }

    /**
     * Tries to find value by its key in foreign table. If no, throws an exception.
     */
    private Object getValueByForeignKeyIndex(IBindingContext bindingContext,
                                             ITable foreignTable,
                                             int foreignKeyIndex,
                                             IdentifierNode[] foreignKeyTableAccessorChainTokens,
                                             ILogicalTable valueTable,
                                             String key) throws SyntaxNodeException {

        Object result;
        IOpenClass resType;

        try {
            if (foreignKeyColumnChainTokens.length == 0) {
                foreignKeyColumnChainTokens = ArrayUtils.add(foreignKeyColumnChainTokens,
                        foreignTable.getColumnName(foreignKeyIndex));
                var foreignColumnDescriptor = foreignTable.getDataModel().getDescriptor(foreignKeyIndex);
                if (foreignColumnDescriptor instanceof ForeignKeyColumnDescriptor descriptor
                        && descriptor.isReference()) {
                    // In the case when foreign key is like: ">policies.driver"
                    var endOfChain = descriptor.foreignKeyColumnChainTokens;
                    foreignKeyColumnChainTokens = ArrayUtils.addAll(foreignKeyColumnChainTokens, endOfChain);
                }
            }
            result = foreignTable.findObject(foreignKeyIndex, key, bindingContext);
            resType = foreignTable.getDataModel().getType();

            if (result == null) {
                throw createIndexNotFoundError(foreignTable, valueTable, key, null, bindingContext);
            }

            if (!ArrayUtils.isEmpty(foreignKeyTableAccessorChainTokens)) {
                var chainRes = getChainObject(bindingContext,
                        resType,
                        result,
                        foreignKeyTableAccessorChainTokens);
                if (chainRes == null) {
                    throw createIndexNotFoundError(foreignTable, valueTable, key, null, bindingContext);
                }
                result = chainRes.value();
            }

        } catch (SyntaxNodeException ex) {
            throw createIndexNotFoundError(foreignTable, valueTable, key, ex, bindingContext);
        }

        return result;
    }

    private SyntaxNodeException createIndexNotFoundError(ITable foreignTable,
                                                         ILogicalTable valuesTable,
                                                         String src,
                                                         Exception ex,
                                                         IBindingContext bindingContext) {

        String message = MessageUtils.getUnknownForeignKeyIndexErrorMessage(src, foreignTable.getName());
        return SyntaxNodeExceptionUtils
                .createError(message, ex, null, new GridCellSourceCodeModule(valuesTable.getSource(), bindingContext));
    }

    /**
     * Method is using to load data from foreign table, using foreign key (see
     * {@link DataTableBindHelper#getForeignKeyTokens(IBindingContext, ILogicalTable, int)}). Is used when data table is
     * represents <b>AS</b> a constructor (see {@link #isConstructor()}).
     */
    public Object getLiteralByForeignKey(IOpenClass fieldType,
                                         ILogicalTable valuesTable,
                                         IDataBase db,
                                         IBindingContext bindingContext) throws SyntaxNodeException {

        var foreignKeyTableName = foreignKeyTable.getIdentifier();
        var foreignTable = db.getTable(foreignKeyTableName);
        Object result = null;

        var foreignKeyIndex = 0;
        String columnName;

        if (foreignKey != null) {
            columnName = foreignKey.getIdentifier();
            foreignKeyIndex = foreignTable.getColumnIndex(columnName);
        }

        var valuesAnArray = isValuesAnArray(fieldType);

        if (!valuesAnArray) {

            var value = getCellStringValue(valuesTable);

            if (value != null && !value.isEmpty()) {
                result = getValueByForeignKeyIndex(bindingContext,
                        foreignTable,
                        foreignKeyIndex,
                        foreignKeyTableAccessorChainTokens,
                        valuesTable,
                        value);
            }

        } else {

            var values = new ArrayList<>();
            var valuesHeight = valuesTable.getHeight();

            for (var i = 0; i < valuesHeight; i++) {

                var valueTable = valuesTable.getRow(i);
                var value = getCellStringValue(valueTable);

                if (value == null || value.isEmpty()) {
                    break;
                }

                var res = getValueByForeignKeyIndex(bindingContext,
                        foreignTable,
                        foreignKeyIndex,
                        foreignKeyTableAccessorChainTokens,
                        valueTable,
                        value);
                values.add(res);
            }

            var componentType = fieldType.getAggregateInfo().getComponentType(fieldType);
            result = RuleRowHelper.makeAggregate(fieldType, componentType, values);
        }

        return result;
    }

    /**
     * Returns <code>TRUE</code> if instance has foreign key table.
     */
    @Override
    public boolean isReference() {
        return foreignKeyTable != null;
    }

    /**
     * Method is using to load data from foreign table, using foreign key (see
     * {@link DataTableBindHelper#getForeignKeyTokens(IBindingContext, ILogicalTable, int)}). Is used when data table is
     * represents as <b>NOT</b> a constructor (see {@link #isConstructor()}).
     */
    public void populateLiteralByForeignKey(Object target,
                                            ILogicalTable valuesTable,
                                            IDataBase db,
                                            IBindingContext cxt,
                                            IRuntimeEnv env) throws SyntaxNodeException {
        if (getField() != null && foreignKeyTable != null) {

            var foreignKeyTableName = foreignKeyTable.getIdentifier();
            var foreignTable = db.getTable(foreignKeyTableName);
            if (foreignTable == null) {
                throw SyntaxNodeExceptionUtils.createError("Table '%s' is not found.".formatted(foreignKeyTableName),
                        foreignKeyTable);
            }

            var foreignKeyIndex = getForeignKeyIndex(foreignTable);

            // table will have 1xN size
            //
            valuesTable = LogicalTableHelper.make1ColumnTable(valuesTable);

            var fieldType = getField().getType();

            var resType = foreignTable.getDataModel().getType();
            var s = getCellStringValue(valuesTable);
            resType = resolveReferencedType(foreignTable, foreignKeyIndex, valuesTable, s, resType, cxt);

            var f = isAssignedAsWhole(fieldType, resType);

            if (isSupportMultirows()) {
                populateLiteralByForeignKeyWithMultiRowSupport(target,
                        valuesTable,
                        cxt,
                        foreignTable,
                        foreignKeyIndex,
                        !f,
                        resType,
                        env);
                return;
            }

            if (f) {
                if (!StringUtils.isEmpty(s)) {
                    var cast = getImplicitCast(cxt, resType, fieldType);
                    var res = getValueByForeignKeyIndex(cxt,
                            foreignTable,
                            foreignKeyIndex,
                            foreignKeyTableAccessorChainTokens,
                            valuesTable,
                            s);
                    getField().set(target, cast.convert(res), env);
                }
            } else {
                populateValuesByForeignKey(target, valuesTable, cxt, foreignTable, foreignKeyIndex, resType, env);
            }
        }
    }

    /**
     * Returns the type of the value the cell refers to. It is the type of the foreign table, or the type of the
     * field of it that the accessor chain selects.
     */
    private IOpenClass resolveReferencedType(ITable foreignTable,
                                             int foreignKeyIndex,
                                             ILogicalTable valuesTable,
                                             String s,
                                             IOpenClass resType,
                                             IBindingContext cxt) throws SyntaxNodeException {
        if (!StringUtils.isEmpty(s)) {
            var result = foreignTable.findObject(foreignKeyIndex, s, cxt);
            if (result != null) {
                var chainRes = getChainObject(cxt,
                        resType,
                        result,
                        foreignKeyTableAccessorChainTokens);
                if (chainRes == null) {
                    throw createIndexNotFoundError(foreignTable, valuesTable, s, null, cxt);
                }
                return chainRes.type();
            }
        }
        return resType;
    }

    /**
     * Checks whether the field is assigned the referenced value itself, and not a collection of the referenced values.
     */
    private static boolean isAssignedAsWhole(IOpenClass fieldType, IOpenClass resType) {
        var isCollection = ClassUtils.isAssignable(fieldType.getInstanceClass(), Collection.class);

        if (fieldType.isArray()) {
            return !Objects.equals(fieldType.getComponentClass().getInstanceClass(), resType.getInstanceClass());
        } else if (isCollection) {
            return fieldType.isAssignableFrom(resType);
        }
        return true;
    }

    private IOpenCast getImplicitCast(IBindingContext cxt,
                                      IOpenClass resType,
                                      IOpenClass fieldType) throws SyntaxNodeException {
        var cast = cxt.getCast(resType, fieldType);
        if (cast == null || !cast.isImplicit()) {
            String message = MessageUtils
                    .getIncompatibleTypesErrorMessage(getField(), fieldType, resType);
            throw SyntaxNodeExceptionUtils.createError(message, null, foreignKeyTable);
        }
        return cast;
    }

    /**
     * Sets the field to an array or a collection of the values referenced by the cell.
     */
    private void populateValuesByForeignKey(Object target,
                                            ILogicalTable valuesTable,
                                            IBindingContext cxt,
                                            ITable foreignTable,
                                            int foreignKeyIndex,
                                            IOpenClass resType,
                                            IRuntimeEnv env) throws SyntaxNodeException {
        var fieldType = getField().getType();
        var componentType = getComponentType(fieldType);
        IOpenCast cast = null;
        if (fieldType.isArray()) {
            cast = cxt.getCast(resType, componentType);
            if (cast == null || !cast.isImplicit()) {
                String message = MessageUtils
                        .getIncompatibleTypesErrorMessage(getField(), fieldType, resType.getArrayType(1));
                throw SyntaxNodeExceptionUtils.createError(message, null, foreignKeyTable);
            }
        }
        // processing array or list values.
        var cellValues = getArrayValuesByForeignKey(valuesTable,
                cxt,
                foreignTable,
                foreignKeyIndex,
                foreignKeyTableAccessorChainTokens);
        // Cell can contain empty reference value. As a result we
        // will
        // receive collection with one null value element. The
        // following code snippet
        // searches null value elements and removes them.
        //

        var values = CollectionUtils.findAll(cellValues, Objects::nonNull);
        if (!values.isEmpty()) {
            var v = makeAggregate(fieldType, componentType, values, cast);
            getField().set(target, v, env);
        }
    }

    /** The values, each cast when a cast is given, collected into an array or a collection of the field type. */
    private static Object makeAggregate(IOpenClass fieldType,
                                        IOpenClass componentType,
                                        List<Object> values,
                                        @Nullable IOpenCast cast) {
        var converted = cast == null ? values : values.stream().map(cast::convert).toList();
        return RuleRowHelper.makeAggregate(fieldType, componentType, converted);
    }

    private IOpenClass getComponentType(IOpenClass fieldType) {
        return isValuesAnArray() ? fieldType.getAggregateInfo().getComponentType(fieldType) : JavaOpenClass.OBJECT;
    }

    // Each row value resolves against the foreign table with the binding and runtime state of the load.
    @SuppressWarnings("java:S107")
    private void populateLiteralByForeignKeyWithMultiRowSupport(Object target,
                                                                ILogicalTable valuesTable,
                                                                IBindingContext cxt,
                                                                ITable foreignTable,
                                                                int foreignKeyIndex,
                                                                boolean isCollection,
                                                                IOpenClass resType,
                                                                IRuntimeEnv env) throws SyntaxNodeException {
        var context = (DatatypeArrayMultiRowElementContext) env.getLocalFrame()[0];
        var fieldType = getField().getType();
        for (var i = 0; i < valuesTable.getSource().getHeight(); i++) {
            context.setRow(i);
            if (isExpectedElements() && !givesExpectedValue(valuesTable.getSource(), i, context)) {
                continue;
            }
            var logicalTable = LogicalTableHelper
                    .logicalTable(valuesTable.getSource().getSubtable(0, i, 1, 1))
                    .getSubtable(0, 0, 1, 1);
            var s = isCollection ? null : getCellStringValue(logicalTable);
            if (isCollection) {
                addValuesByForeignKey(target, logicalTable, cxt, foreignTable, foreignKeyIndex, fieldType, env);
            } else if (StringUtils.isNotEmpty(s)) {
                var res = getValueByForeignKeyIndex(cxt,
                        foreignTable,
                        foreignKeyIndex,
                        foreignKeyTableAccessorChainTokens,
                        logicalTable,
                        s);
                var cast = getImplicitCast(cxt, resType, fieldType);
                getField().set(target, cast.convert(res), env);
            }
        }
    }

    /**
     * Whether a line gives keys to an expected element. A cell merged over the lines of an element gives its keys once.
     */
    private boolean givesExpectedValue(IGridTable cells, int line, DatatypeArrayMultiRowElementContext context) {
        var collection = getElementCollections().getLast();
        return context.startsExpectedElement(collection) || context.isInExpectedElement(collection)
                && !GridTableUtils.isSameMergedCell(cells.getCell(0, line), cells.getCell(0, line - 1));
    }

    /**
     * Adds the values referenced by a row of the cell to the array or the collection of the field.
     */
    @SuppressWarnings("unchecked")
    private void addValuesByForeignKey(Object target,
                                       ILogicalTable logicalTable,
                                       IBindingContext cxt,
                                       ITable foreignTable,
                                       int foreignKeyIndex,
                                       IOpenClass fieldType,
                                       IRuntimeEnv env) throws SyntaxNodeException {
        var cellValues = getArrayValuesByForeignKey(logicalTable,
                cxt,
                foreignTable,
                foreignKeyIndex,
                foreignKeyTableAccessorChainTokens);
        var values = CollectionUtils.findAll(cellValues, Objects::nonNull);
        if (values.isEmpty()) {
            // a line without keys defines no element
            return;
        }
        var currentValue = getField().get(target, env);
        Object v;
        if (!ClassUtils.isAssignable(fieldType.getInstanceClass(), Collection.class)) {
            v = withValues(currentValue, values, getComponentType(fieldType), fieldType);
        } else if (currentValue == null) {
            v = RuleRowHelper.makeAggregate(fieldType, getComponentType(fieldType), values);
        } else {
            ((Collection<Object>) currentValue).addAll(values);
            v = currentValue;
        }
        getField().set(target, v, env);
    }

    /** A new array of the elements of the given one, if any, followed by the values. */
    private static Object withValues(@Nullable Object array,
                                     List<Object> values,
                                     IOpenClass componentType,
                                     IOpenClass fieldType) {
        var shift = array == null ? 0 : Array.getLength(array);
        var v = fieldType.getAggregateInfo().makeIndexedAggregate(componentType, shift + values.size());
        if (array != null) {
            System.arraycopy(array, 0, v, 0, shift);
        }
        for (var j = 0; j < values.size(); j++) {
            ArrayElements.set(v, j + shift, values.get(j));
        }
        return v;
    }

    /**
     * Finds the cell that holds the key in the table this column refers to, in the row of the record the key finds.
     *
     * <p>Gives {@code null} when no record of that table has the key.
     *
     * @param foreignTable the table this column refers to
     */
    public @Nullable ICell findKeyCell(ITable foreignTable, String key) {
        var foreignKeyIndex = getForeignKeyIndex(foreignTable);
        return foreignKeyIndex < 0 ? null : foreignTable.findKeyCell(foreignKeyIndex, key);
    }

    private int getForeignKeyIndex(ITable foreignTable) {
        if (foreignTable != null) {
            if (foreignKey != null) {
                var columnName = foreignKey.getIdentifier();
                return foreignTable.getColumnIndex(columnName);
            }
            return foreignTable.getDataModel().getKeyColumnIndex();
        }
        return -1;
    }

    public @Nullable DomainOpenClass getDomainClassForForeignTable(IDataBase db) throws SyntaxNodeException {
        if (foreignKeyTable != null) {
            var foreignKeyTableName = foreignKeyTable.getIdentifier();
            var foreignTable = db.getTable(foreignKeyTableName);

            var foreignKeyIndex = getForeignKeyIndex(foreignTable);
            if (foreignKeyIndex == -1) {
                return null;
            }

            return getDomainClass(foreignTable, foreignKeyIndex);
        }

        return null;
    }

    private DomainOpenClass getDomainClass(ITable foreignTable, int foreignKeyIndex) throws SyntaxNodeException {
        // A key column with no field holds no keys to choose from.
        if (getField() == null || foreignTable.getColumnDescriptor(foreignKeyIndex) == null) {
            return null;
        }
        final var foreignTableValues = foreignTable.getUniqueValues(foreignKeyIndex);

        var columnType = foreignTable.getColumnType(foreignKeyIndex);
        if (columnType == null || !columnType.isSimple()) {
            columnType = JavaOpenClass.OBJECT;
        }
        Object[] foreignArray = new Object[foreignTableValues.size()];
        var i = 0;
        for (Object foreignValue : foreignTableValues) {
            foreignArray[i] = foreignValue;

            // If String - no need to convert to Object and later format back.
            // Otherwise will be formatted later.
            if (foreignValue != null && !(foreignValue instanceof String)) {
                IObjectToDataConvertor convertor = ObjectToDataConvertorFactory
                        .getConvertor(columnType.getInstanceClass(), foreignValue.getClass());
                if (convertor != ObjectToDataConvertorFactory.NO_Convertor) {
                    foreignArray[i] = convertor.convert(foreignValue);
                }
            }
            i++;
        }
        var domain = new EnumDomain<>(foreignArray);
        return new DomainOpenClass(getField().getName(), columnType, domain, null, null);
    }

    private ResultChainObject getChainObject(IBindingContext bindingContext,
                                             IOpenClass resType,
                                             Object parentObj,
                                             IdentifierNode[] fieldChainTokens) {
        var resObj = parentObj;
        if (fieldChainTokens.length > 1) {
            IOpenField openField = DataTableBindHelper.processFieldsChain(bindingContext,
                    null,
                    resType,
                    ArrayUtils.subarray(fieldChainTokens, 1, fieldChainTokens.length));
            if (openField == null) {
                return null;
            }
            resObj = openField.get(resObj, new SimpleRulesVM().getRuntimeEnv());
            resType = openField.getType();
        }
        return new ResultChainObject(resObj, resType);
    }

    public @Nullable IOpenField getForeignKeyField(IOpenClass type, IDataBase db) {
        if (foreignKeyColumnChainTokens.length > 0) {
            var fieldName = foreignKeyColumnChainTokens[foreignKeyColumnChainTokens.length - 1];

            if (isValuesAnArray(type)) {
                type = type.getComponentClass();
            }

            ITable table = db == null || foreignKeyTable == null ? null : db.getTable(foreignKeyTable.getIdentifier());
            return table == null ? type.getField(fieldName) : DataTableBindHelper.findField(fieldName, table, type);
        }
        return null;
    }

    record ResultChainObject(Object value, IOpenClass type) {
    }
}
