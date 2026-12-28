package org.openl.rules.data;

import static org.openl.rules.table.GridTableUtils.isSameMergedCell;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import lombok.Getter;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;

import org.openl.base.INamedThing;
import org.openl.binding.IBindingContext;
import org.openl.binding.impl.BindHelper;
import org.openl.exception.OpenLCompilationException;
import org.openl.rules.OpenlToolAdaptor;
import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.table.ICell;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.ILogicalTable;
import org.openl.rules.table.LogicalTableHelper;
import org.openl.rules.table.openl.GridCellSourceCodeModule;
import org.openl.rules.table.xls.XlsUrlParser;
import org.openl.rules.testmethod.TestMethodHelper;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.syntax.exception.SyntaxNodeExceptionUtils;
import org.openl.syntax.impl.IdentifierNode;
import org.openl.types.IOpenClass;
import org.openl.util.ArrayElements;
import org.openl.util.BiMap;
import org.openl.util.MessageUtils;
import org.openl.vm.IRuntimeEnv;

public class Table implements ITable {

    private ILogicalTable logicalTable;
    @Getter
    private ITableModel dataModel;

    private String tableName;
    @Getter
    private TableSyntaxNode tableSyntaxNode;

    @Getter
    private Object dataArray;
    private List<DatatypeArrayMultiRowElementContext> dataContextCache;
    /**
     * The index of the element of each collection that each line of each record defined, kept outside the execution
     * mode for the tools that read the table back, such as the Markdown writer: {@code null} for a table without such
     * collections.
     */
    private @Nullable List<Map<String, int[]>> elementIndexes;

    private BiMap<Integer, Object> rowIndexMap;
    private @Nullable Map<Integer, String> primaryIndexMap;
    private final Map<String, Integer> primaryKeyRows = new HashMap<>();
    /** The rows whose {@code _PK_} value another row has taken, with that value, in the order of the rows. */
    private final Map<Integer, String> duplicatedKeyRows = new TreeMap<>();
    private Map<Integer, Integer> dataIdxToTableRowNum;
    @Getter
    private XlsNodeTypes xlsNodeType;
    @Getter
    private String uri;

    public Table(ITableModel dataModel, ILogicalTable data) {
        this.dataModel = dataModel;
        this.logicalTable = data;
    }

    public Table(String tableName, TableSyntaxNode tsn) {
        this.tableName = tableName;
        this.tableSyntaxNode = tsn;
        this.xlsNodeType = tsn.getNodeType();
        this.uri = tsn.getUri();
    }

    @Override
    public void clearOddDataForExecutionMode() {
        this.tableSyntaxNode = null;
    }

    @Override
    public void setData(ILogicalTable dataWithHeader) {
        logicalTable = dataWithHeader;
    }

    @Override
    public ILogicalTable getData() {
        return logicalTable;
    }

    @Override
    public void setModel(ITableModel dataModel) {
        this.dataModel = dataModel;
    }

    @Override
    public int getColumnIndex(String columnName) {
        for (ColumnDescriptor descriptor : dataModel.getDescriptors()) {
            if (descriptor.getName().equals(columnName)) {
                return descriptor.getColumnIdx();
            }
        }

        return -1;
    }

    @Override
    public @Nullable String getColumnName(int n) {
        var columnDescriptor = dataModel.getDescriptor(n);
        return columnDescriptor != null ? columnDescriptor.getName() : null;
    }

    @Override
    public IOpenClass getColumnType(int n) {
        return Optional.ofNullable(dataModel.getDescriptor(n))
                .filter(descriptor -> !descriptor.isConstructor())
                .map(ColumnDescriptor::getType)
                .orElse(null);
    }

    @Override
    public IGridTable getHeaderTable() {
        return logicalTable.getRow(0).getSource();
    }

    @Override
    public String getName() {
        return tableName;
    }

    @Override
    public int getNumberOfColumns() {
        return dataModel.getDescriptors().length;
    }

    @Override
    public ColumnDescriptor getColumnDescriptor(int i) {
        return dataModel.getDescriptor(i);
    }

    @Override
    public int getNumberOfRows() {
        return logicalTable.getHeight() - 1;
    }

    @Override
    public synchronized @Nullable String getPrimaryIndexKey(int row) {
        if (primaryIndexMap == null) {
            return null;
        }
        return primaryIndexMap.get(row);
    }

    @Override
    public Integer getRowIndex(Object target) {
        return rowIndexMap.getKey(target);
    }

    @Override
    public IGridTable getRowTable(int row) {
        return logicalTable.getRow(row + 1).getSource();
    }

    int getSize() {
        return Array.getLength(dataArray);
    }

    @Override
    public Map<String, Integer> makeUniqueIndex(int colIdx, IBindingContext cxt) {
        var index = new HashMap<String, Integer>();

        if (dataIdxToTableRowNum == null || dataIdxToTableRowNum.isEmpty()) {
            return Map.of();
        }

        for (Map.Entry<Integer, Integer> entry : dataIdxToTableRowNum.entrySet()) {
            var gridTable = logicalTable.getSubtable(colIdx, entry.getValue(), 1, 1).getSource();
            var key = gridTable.getCell(0, 0).getStringValue();

            String errorMessage = null;
            if (key == null) {
                errorMessage = MessageUtils.EMPTY_UNQ_IDX_KEY;
            } else {
                key = key.trim();
                if (index.containsKey(key)) {
                    errorMessage = MessageUtils.getDuplicatedKeyIndexErrorMessage(key);
                }
            }

            if (errorMessage != null) {
                BindHelper.processError(errorMessage,
                        new GridCellSourceCodeModule(gridTable), cxt);
                break;
            }

            index.put(key, entry.getKey());
        }

        return Collections.unmodifiableMap(index);
    }

    @Override
    public Collection<Object> getUniqueValues(int colIdx) throws SyntaxNodeException {

        var values = new LinkedHashSet<>();

        if (dataIdxToTableRowNum == null || dataIdxToTableRowNum.isEmpty()) {
            return List.of();
        }

        for (Map.Entry<Integer, Integer> entry : dataIdxToTableRowNum.entrySet()) {

            var gridTable = logicalTable.getSubtable(colIdx, entry.getValue(), 1, 1).getSource();
            var value = gridTable.getCell(0, 0).getObjectValue();

            if (value == null) {
                throw SyntaxNodeExceptionUtils.createError(MessageUtils.EMPTY_UNQ_IDX_KEY,
                        new GridCellSourceCodeModule(gridTable));
            }

            if (!values.add(value)) {
                throw SyntaxNodeExceptionUtils.createError(
                        MessageUtils.getDuplicatedKeyIndexErrorMessage(String.valueOf(value)),
                        new GridCellSourceCodeModule(gridTable));
            }
        }

        return values;
    }

    @Override
    public void populate(IDataBase dataBase, IBindingContext bindingContext) {

        var rows = logicalTable.getHeight();
        var columns = logicalTable.getWidth();

        var hasError = validateOnErrors(bindingContext, dataBase, columns);

        if (hasError) {
            dataContextCache = null;
            return;
        }

        var dataArrayLength = Array.getLength(dataArray);
        for (var i = 0; i < dataArrayLength; i++) {
            var env = bindingContext.getOpenL().getVm().getRuntimeEnv();
            Object target = ArrayElements.get(dataArray, i);
            env.pushThis(target);

            var rowNum = dataIdxToTableRowNum.get(i);
            // calculate height
            int height;
            if (i + 1 < dataArrayLength) {
                height = dataIdxToTableRowNum.get(i + 1) - rowNum;
            } else {
                height = rows - rowNum;
            }

            var context = getCachedContext(i);
            if (context == null) {
                context = new DatatypeArrayMultiRowElementContext();
            }
            env.pushLocalFrame(new Object[]{context});
            for (var j = 0; j < columns; j++) {
                var descriptor = dataModel.getDescriptor(j);

                if (descriptor instanceof ForeignKeyColumnDescriptor fkDescriptor && fkDescriptor.isReference()) {
                    target = populateByForeignKey(fkDescriptor,
                            target,
                            logicalTable.getSubtable(j, rowNum, 1, height),
                            dataBase,
                            bindingContext,
                            env);
                }
            }
            env.popLocalFrame();
            env.popThis();
        }
        // OpenL Rule Services read no table back
        if (dataContextCache != null && !bindingContext.isExecutionMode()) {
            elementIndexes = dataContextCache.stream().map(DatatypeArrayMultiRowElementContext::indexes).toList();
        }
        // clear cache
        dataContextCache = null;
    }

    /**
     * Populates the target by a foreign key column. A constructor column creates a new target instead.
     *
     * @return the target to populate by the next columns
     */
    private Object populateByForeignKey(ForeignKeyColumnDescriptor fkDescriptor,
                                        Object target,
                                        ILogicalTable valuesTable,
                                        IDataBase dataBase,
                                        IBindingContext bindingContext,
                                        IRuntimeEnv env) {
        try {
            if (fkDescriptor.isConstructor()) {
                return fkDescriptor.getLiteralByForeignKey(dataModel.getType(),
                        valuesTable,
                        dataBase,
                        bindingContext);
            }
            fkDescriptor.populateLiteralByForeignKey(target,
                    valuesTable,
                    dataBase,
                    bindingContext,
                    env);
        } catch (SyntaxNodeException e) {
            bindingContext.addError(e);
        }
        return target;
    }

    private boolean validateOnErrors(IBindingContext bindingContext, IDataBase dataBase, int columns) {
        var hasError = false;
        // Validation
        for (var j = 0; j < columns; j++) {
            SyntaxNodeException ex = null;
            var descriptor = dataModel.getDescriptor(j);
            if (descriptor instanceof ForeignKeyColumnDescriptor fkDescriptor && fkDescriptor.isReference()) {
                ex = validateForeignKey(fkDescriptor, bindingContext, dataBase);
            }
            if (ex != null) {
                bindingContext.addError(ex);
                hasError = true;
            }
        }
        return hasError;
    }

    /**
     * Checks that the foreign table and its key column exist, and builds the unique index of that column.
     *
     * @return the error found, or {@code null} if there is none
     */
    private static SyntaxNodeException validateForeignKey(ForeignKeyColumnDescriptor fkDescriptor,
                                                          IBindingContext bindingContext,
                                                          IDataBase dataBase) {
        SyntaxNodeException ex = null;
        var foreignKeyTable = fkDescriptor.getForeignKeyTable();
        var foreignKey = fkDescriptor.getForeignKey();
        var foreignKeyTableName = foreignKeyTable.getIdentifier();
        var foreignTable = dataBase.getTable(foreignKeyTableName);

        if (foreignTable == null) {
            String message = MessageUtils.getTableNotFoundErrorMessage(foreignKeyTableName);
            ex = SyntaxNodeExceptionUtils.createError(message, null, foreignKeyTable);
        } else {
            if (foreignKey != null) {
                var columnName = foreignKey.getIdentifier();
                var foreignKeyIndex = foreignTable.getColumnIndex(columnName);
                if (foreignKeyIndex == -1) {
                    String message = MessageUtils.getColumnNotFoundErrorMessage(columnName);
                    ex = SyntaxNodeExceptionUtils.createError(message, null, foreignKey);
                } else {
                    foreignTable.getColumnDescriptor(foreignKeyIndex)
                            .getUniqueIndex(foreignTable, foreignKeyIndex, bindingContext);
                }
            } else {
                ex = validateDefaultForeignKey(foreignTable, foreignKeyTable, bindingContext);
            }
        }
        return ex;
    }

    /**
     * Builds the unique index of the key column of the foreign table, and checks that the foreign table has no
     * compilation errors.
     *
     * @return the error found, or {@code null} if there is none
     */
    private static SyntaxNodeException validateDefaultForeignKey(ITable foreignTable,
                                                                 IdentifierNode foreignKeyTable,
                                                                 IBindingContext bindingContext) {
        SyntaxNodeException ex = null;
        var foreignKeyTableName = foreignKeyTable.getIdentifier();
        var foreignDataModel = foreignTable.getDataModel();
        var d1 = foreignDataModel.getDescriptors()[0];
        // A first column with no field holds no keys to index.
        if (!d1.isPrimaryKey() && foreignDataModel.getDescriptor(0) != null) {
            var foreignKeyIndex = foreignDataModel.getKeyColumnIndex();
            foreignTable.getColumnDescriptor(foreignKeyIndex)
                    .getUniqueIndex(foreignTable, foreignKeyIndex, bindingContext);

        }

        var errors = bindingContext.getErrors();
        for (SyntaxNodeException error : errors) {
            var sourceLocation = error.getSourceLocation();
            if (sourceLocation != null && foreignTable.getTableSyntaxNode()
                    .getUriParser()
                    .intersects(new XlsUrlParser(sourceLocation))) {
                String message = MessageUtils
                        .getForeignTableCompilationErrorsMessage(foreignKeyTableName);
                ex = SyntaxNodeExceptionUtils.createError(message, null, foreignKeyTable);
            }
        }
        return ex;
    }

    @Override
    public void preLoad(OpenlToolAdaptor openlAdapter) throws OpenLCompilationException {
        var rows = logicalTable.getHeight();
        var startRow = getStartRowForData();

        try {
            if (tableSyntaxNode.getNodeType() == XlsNodeTypes.XLS_DATA && isSupportMultirow()) {
                // process not merged rows as merged if they have the same value in first column
                var resultContainer = new ArrayList<>();
                var dataContexts = new ArrayList<DatatypeArrayMultiRowElementContext>();

                processMultirowDataTable(resultContainer, openlAdapter, dataContexts, startRow, rows);

                dataArray = Array.newInstance(dataModel.getInstanceClass(), resultContainer.size());
                for (var i = 0; i < resultContainer.size(); i++) {
                    ArrayElements.set(dataArray, i, resultContainer.get(i));
                }
                this.dataContextCache = Collections.unmodifiableList(dataContexts);
            } else {
                dataArray = Array.newInstance(dataModel.getInstanceClass(), rows - startRow);
                var multiRowGroups = getMultiRowGroups();
                // the references of a row find the multi-row elements the row defined
                var dataContexts = multiRowGroups.isEmpty() && expectedElementColumns().isEmpty() ? null
                        : new ArrayList<DatatypeArrayMultiRowElementContext>();
                for (var rowNum = startRow; rowNum < rows; rowNum++) {
                    var context = processRow(openlAdapter, multiRowGroups, startRow, rowNum);
                    if (dataContexts != null) {
                        dataContexts.add(context);
                    }
                }
                if (dataContexts != null) {
                    this.dataContextCache = Collections.unmodifiableList(dataContexts);
                }
            }
        } finally {
            // the rows read before a failure tell their repeated keys too
            reportDuplicatedKeys(openlAdapter.getBindingContext(), startRow);
        }
    }

    /**
     * Reports each {@code _PK_} value another row has taken as an error on the cell that repeats it.
     */
    private void reportDuplicatedKeys(IBindingContext bindingContext, int startRow) {
        var keyColumn = Arrays.stream(dataModel.getDescriptors())
                .filter(descriptor -> descriptor != null && descriptor.isPrimaryKey())
                .findFirst();
        if (keyColumn.isPresent()) {
            duplicatedKeyRows.forEach((row, key) -> BindHelper.processError(
                    MessageUtils.getDuplicatedKeyIndexErrorMessage(key),
                    new GridCellSourceCodeModule(
                            logicalTable.getSubtable(keyColumn.get().getColumnIdx(), row + startRow, 1, 1).getSource()),
                    bindingContext));
        }
        duplicatedKeyRows.clear();
    }

    /**
     * Whether the records of a Data table take several lines, each of its columns reading every line.
     */
    boolean isMultiRowData() {
        return tableSyntaxNode.getNodeType() == XlsNodeTypes.XLS_DATA && isSupportMultirow();
    }

    private boolean isSupportMultirow() {
        return Arrays.stream(dataModel.getDescriptors()).anyMatch(ColumnDescriptor::isSupportMultirows);
    }

    private void processMultirowDataTable(List<Object> resultContainer,
                                          OpenlToolAdaptor openlAdapter,
                                          List<DatatypeArrayMultiRowElementContext> dataContexts,
                                          int startRow,
                                          int rows) throws OpenLCompilationException {

        var groups = groupColumns(descriptor -> descriptor.getField() != null && !descriptor.isReference());
        try {
            parseRowsAndPopulateRootLiteral(resultContainer, dataContexts, groups, openlAdapter, startRow, rows);
        } catch (SyntaxNodeException e) {
            openlAdapter.getBindingContext().addError(e);
        }
    }

    /**
     * Groups the columns by the object they define, in the order of the depth of the objects.
     *
     * <p>A group keeps its place even when the filter accepts none of its columns.
     */
    private List<ColumnGroup> groupColumns(Predicate<ColumnDescriptor> filter) {
        var columnsByKey = new TreeMap<ColumnDescriptor.ColumnGroupKey, List<ColumnDescriptor>>();
        for (ColumnDescriptor descriptor : dataModel.getDescriptors()) {
            columnsByKey.computeIfAbsent(descriptor.getGroupKey(), k -> new ArrayList<>()).add(descriptor);
        }
        var groups = new ArrayList<ColumnGroup>(columnsByKey.size());
        for (var entry : columnsByKey.entrySet()) {
            var columns = entry.getValue().stream().filter(filter).toList();
            var cells = columnsByKey.entrySet()
                    .stream()
                    .filter(other -> entry.getKey().contains(other.getKey()))
                    .flatMap(other -> other.getValue().stream())
                    .toList();
            groups.add(new ColumnGroup(columns, cells));
        }
        return groups;
    }

    /**
     * The columns that define an object, and every column of the object and of the objects nested in it, whose cells
     * tell whether a row has values for the object.
     */
    private record ColumnGroup(List<ColumnDescriptor> columns, List<ColumnDescriptor> cells) {
    }

    private void parseRowsAndPopulateRootLiteral(List<Object> resultContainer,
                                                 List<DatatypeArrayMultiRowElementContext> dataContexts,
                                                 List<ColumnGroup> groups,
                                                 OpenlToolAdaptor openlAdapter,
                                                 int startRow,
                                                 int rows) throws OpenLCompilationException {

        List<ColumnDescriptor> descriptors = groups.getFirst().columns();

        var rowValues = parseRootRowValues(descriptors, openlAdapter, startRow, rows);

        var env = openlAdapter.getOpenl().getVm().getRuntimeEnv();
        for (var rowNum = 0; rowNum < rowValues.length; rowNum++) {
            var height = 1;
            var thisRow = rowValues[rowNum];
            if (thisRow == null) {
                continue;
            }
            var literal = createLiteral();
            addToRowIndex(rowNum, literal);
            for (var j = rowNum + 1; j < rowValues.length; j++) {
                var nextRow = rowValues[j];
                if (hasSameValues(descriptors, nextRow, thisRow)) {
                    rowValues[j] = null;
                    addToRowIndex(j, literal);
                    height++;
                } else {
                    break;
                }
            }

            var context = new DatatypeArrayMultiRowElementContext();
            env.pushLocalFrame(new Object[]{context});
            env.pushThis(literal);
            try {
                for (var group : groups) {
                    parseRowsAndPopulateLiteral(literal, group, openlAdapter, env, rowNum + startRow, height);
                }
                bindDataIndexWithTableRowNum(resultContainer.size(), rowNum + startRow);
                resultContainer.add(literal);
                dataContexts.add(context);
            } finally {
                env.popThis();
                env.popLocalFrame();
            }
        }
    }

    /**
     * Parses the values of the root descriptors in each row.
     */
    private Object[][] parseRootRowValues(List<ColumnDescriptor> descriptors,
                                          OpenlToolAdaptor openlAdapter,
                                          int startRow,
                                          int rows) {
        Object[][] rowValues = new Object[rows - startRow][descriptors.size()];
        for (var rowNum = startRow; rowNum < rows; rowNum++) {
            for (var colNum = 0; colNum < descriptors.size(); colNum++) {
                var descriptor = descriptors.get(colNum);
                ILogicalTable valuesTable = LogicalTableHelper
                        .make1ColumnTable(logicalTable.getSubtable(descriptor.getColumnIdx(), rowNum, 1, 1));
                var prevRes = ColumnDescriptor.PREV_RES_EMPTY;
                var width = valuesTable.getSource().getWidth();
                for (var i = 0; i < valuesTable.getSource().getHeight(); i++) {
                    var cellTable = lineOf(valuesTable.getSource(), i, width);
                    var res = descriptor.parseCellValue(cellTable, openlAdapter);
                    if (!descriptor.isSameValue(res, prevRes)) {
                        rowValues[rowNum - startRow][colNum] = res;
                        prevRes = res;
                    }
                }
            }
        }
        return rowValues;
    }

    /**
     * Checks whether each value of a row is the same as the value of the other row in the same column.
     */
    private static boolean hasSameValues(List<ColumnDescriptor> descriptors, Object[] row, Object[] otherRow) {
        var isSameRow = true;
        for (var k = 0; k < otherRow.length; k++) {
            isSameRow = descriptors.get(k).isSameValue(row[k], otherRow[k]);
            if (!isSameRow) {
                break;
            }
        }
        return isSameRow;
    }

    private void parseRowsAndPopulateLiteral(Object literal,
                                             ColumnGroup group,
                                             OpenlToolAdaptor openlAdapter,
                                             IRuntimeEnv env,
                                             int rowNum,
                                             int height) {

        var descriptors = group.columns();
        if (descriptors.isEmpty()) {
            return;
        }
        var context = (DatatypeArrayMultiRowElementContext) env.getLocalFrame()[0];

        var rowValues = parseRowValues(descriptors, openlAdapter, rowNum, height);
        var emptyRows = findEmptyRows(group, rowNum, height, rowValues.length);

        var pkDescriptor = descriptors.getFirst();

        Object[] prevRow = null;
        // a cell under a merged title is an element of its own, even of the same value or key as the cell before
        var shouldSkipMergingSameValues = givesElementPerCell(descriptors, rowNum, height)
                || !pkDescriptor.isPrimaryKey() && !pkDescriptor.isDeclaredClassSupportMultirow();

        try {
            for (var i = 0; i < rowValues.length; i++) {
                boolean isSameRow;
                var thisRow = rowValues[i];
                context.setRow(i);
                if (prevRow == null || shouldSkipMergingSameValues) {
                    isSameRow = false;
                } else {
                    if (pkDescriptor.isPrimaryKey()) {
                        isSameRow = pkDescriptor.isSameValue(thisRow[0], prevRow[0]);
                    } else {
                        isSameRow = hasSameValues(descriptors, thisRow, prevRow);
                    }
                }
                context.setRowValueIsTheSameAsPrevious(isSameRow);
                context.setRowValueIsEmpty(emptyRows[i]);
                setFieldValues(literal, descriptors, thisRow, context, env);

                prevRow = thisRow;
            }
        } finally {
            context.setRowValueIsEmpty(false);
        }
    }

    /**
     * Finds the rows whose cells are blank in every column of the object of the group and of the objects nested in it,
     * the references included.
     */
    private boolean[] findEmptyRows(ColumnGroup group, int rowNum, int height, int lines) {
        var emptyRows = new boolean[lines];
        Arrays.fill(emptyRows, true);
        for (var descriptor : group.cells()) {
            var cells = linesOf(descriptor, rowNum, height);
            for (var i = 0; i < Math.min(lines, cells.getHeight()); i++) {
                if (StringUtils.isNotBlank(cells.getCell(0, i).getStringValue())) {
                    emptyRows[i] = false;
                }
            }
        }
        return emptyRows;
    }

    /**
     * Parses the values of the descriptors in each row of the literal. A column with fewer lines than the others has
     * no value in the lines after its last one.
     */
    private Object[][] parseRowValues(List<ColumnDescriptor> descriptors,
                                      OpenlToolAdaptor openlAdapter,
                                      int rowNum,
                                      int height) {
        var lines = descriptors.stream()
                .map(descriptor -> linesOf(descriptor, rowNum, height))
                .toList();
        var lineCount = lines.stream()
                .mapToInt(IGridTable::getHeight)
                .max()
                .orElse(0);
        var rowValues = new Object[lineCount][descriptors.size()];
        for (var colNum = 0; colNum < descriptors.size(); colNum++) {
            var values = lines.get(colNum);
            for (var i = 0; i < values.getHeight(); i++) {
                rowValues[i][colNum] = lineValue(descriptors.get(colNum), values, i, openlAdapter);
            }
        }
        return rowValues;
    }

    /**
     * Returns the values of a column in the lines of an object, one line to a row of the result.
     *
     * <p>A column keeps the lines of the sheet. The cells of a line of an array are its elements, and a cell merged
     * over several lines stays one cell.
     *
     * <p>A field of the elements of a list, such as {@code bands.band}, is the exception when the object takes one
     * line and the title is merged over several cells. Then each cell is a line of its own and gives one element. In a
     * transposed table these cells are the rows the title is merged over. The other collections of the path are given
     * by index, such as {@code classes[0].bands.band}; an array field keeps its line.
     *
     * <p>A reference to another table gives an element in each cell of an object of one line under a merged title, an
     * array of references too, as the keys of the references are read.
     *
     * @param column the index of the column in the data of the table
     * @param rowNum the first row of the object in the data of the table
     * @param height the number of rows the object takes
     */
    IGridTable linesOf(int column, int rowNum, int height) {
        var descriptor = getColumnDescriptor(column);
        return descriptor == null ? logicalTable.getSubtable(column, rowNum, 1, height).getSource()
                : linesOf(descriptor, rowNum, height);
    }

    /** The values of a column with a field in the lines of an object, as {@link #linesOf(int, int, int)} tells. */
    private IGridTable linesOf(ColumnDescriptor descriptor, int rowNum, int height) {
        var values = valuesOf(descriptor, rowNum, height);
        if (descriptor.isReference()) {
            // the lines a reference reads its keys from, ForeignKeyColumnDescriptor.populateLiteralByForeignKey
            return LogicalTableHelper.make1ColumnTable(values).getSource();
        }
        return isElementPerCell(descriptor, values) ? values.transpose().getSource() : values.getSource();
    }

    /** Whether a column of an object gives an element in each cell, as {@link #isElementPerCell} tells. */
    private boolean givesElementPerCell(List<ColumnDescriptor> descriptors, int rowNum, int height) {
        return descriptors.stream()
                .anyMatch(descriptor -> isElementPerCell(descriptor, valuesOf(descriptor, rowNum, height)));
    }

    private ILogicalTable valuesOf(ColumnDescriptor descriptor, int rowNum, int height) {
        return logicalTable.getSubtable(descriptor.getColumnIdx(), rowNum, 1, height);
    }

    /**
     * Whether each cell of the values of a column in an object gives an element: the column is a field of the elements
     * of a list, not an array, and the object takes one line under a title merged over several cells. A line is a row
     * of the sheet, or a column of it in a transposed table; an object of one row of the table that takes two rows of
     * the sheet gives its elements line by line. A value cell merged over several cells under the title tells no
     * element apart, so the line stays one value, which is an error for several values.
     */
    private static boolean isElementPerCell(ColumnDescriptor descriptor, ILogicalTable values) {
        var cells = values.getSource();
        return cells.getHeight() == 1 && values.getWidth() > 1 && values.getWidth() == cells.getWidth()
                && descriptor.isElementField() && !descriptor.isValuesAnArray();
    }

    /**
     * The value of one line of the values of a column. A cell of an array merged over several lines gives its value on
     * the line it starts on only, so the other lines take the values of their other cells.
     *
     * @return {@code null} when every cell of an array continues a merged cell
     */
    private static @Nullable Object lineValue(ColumnDescriptor descriptor,
                                              IGridTable values,
                                              int line,
                                              OpenlToolAdaptor openlAdapter) {
        var lineTable = LogicalTableHelper.logicalTable(values.getSubtable(0, line, values.getWidth(), 1));
        var continued = descriptor.isValuesAnArray() ? continuedCells(values, lineTable, line) : new int[0];
        if (continued.length > 0 && continued.length == lineTable.getWidth()) {
            return null;
        }
        var value = descriptor.parseCellValue(LogicalTableHelper.make1ColumnTable(lineTable), openlAdapter);
        return continued.length == 0 ? value : withoutElements(value, continued);
    }

    /**
     * The indexes of the cells of a line that belong to a merged cell the line above has too.
     */
    private static int[] continuedCells(IGridTable values, ILogicalTable lineTable, int line) {
        var continued = IntStream.builder();
        var column = 0;
        for (var cell = 0; line > 0 && cell < lineTable.getWidth(); cell++) {
            if (isSameMergedCell(values.getCell(column, line), values.getCell(column, line - 1))) {
                continued.add(cell);
            }
            column += lineTable.getColumnWidth(cell);
        }
        return continued.build().toArray();
    }

    /** The array or the list without the elements at the given ascending indexes. */
    private static @Nullable Object withoutElements(@Nullable Object array, int[] removed) {
        if (array instanceof List<?> list) {
            return IntStream.range(0, list.size())
                    .filter(index -> Arrays.binarySearch(removed, index) < 0)
                    .mapToObj(list::get)
                    .collect(Collectors.toCollection(ArrayList::new));
        }
        if (array == null || !array.getClass().isArray()) {
            return array;
        }
        var kept = IntStream.range(0, Array.getLength(array))
                .filter(index -> Arrays.binarySearch(removed, index) < 0)
                .toArray();
        var result = Array.newInstance(array.getClass().getComponentType(), kept.length);
        for (var i = 0; i < kept.length; i++) {
            System.arraycopy(array, kept[i], result, i, 1);
        }
        return result;
    }

    /**
     * The cells of one line of the values of a column, as one value. A value merged over several lines is read in each
     * of them.
     */
    private static ILogicalTable lineOf(IGridTable values, int line, int width) {
        return LogicalTableHelper.make1ColumnTable(LogicalTableHelper.logicalTable(values.getSubtable(0, line, width, 1)));
    }

    /**
     * Sets the values of a row to the fields of the literal. The values of an array field are appended to the
     * values the field has already.
     */
    private static void setFieldValues(Object literal,
                                       List<ColumnDescriptor> descriptors,
                                       Object[] thisRow,
                                       DatatypeArrayMultiRowElementContext context,
                                       IRuntimeEnv env) {
        for (var k = 0; k < thisRow.length; k++) {
            var descriptor = descriptors.get(k);
            var thisValue = thisRow[k];
            if (descriptor.isValuesAnArray()) {
                var currentValue = descriptor.getFieldValue(literal, env);
                // a value the rows did not set, such as a default one, gives place to the values of the rows
                var valueOfRows = context.isValueOfRows(currentValue) ? currentValue : null;
                var newValue = appendValues(valueOfRows, thisValue);
                if (newValue != valueOfRows) {
                    descriptor.setFieldValue(literal, newValue, env);
                    context.addValueOfRows(newValue);
                }
            } else {
                descriptor.setFieldValue(literal, thisValue, env);
            }
        }
    }

    /**
     * Appends the values of a row to the values of an array or a collection. A collection takes the values of the row
     * in place.
     *
     * @return the values of both, or the given values when the row has none
     */
    @SuppressWarnings("unchecked")
    private static @Nullable Object appendValues(@Nullable Object values, @Nullable Object rowValues) {
        if (ColumnDescriptor.sizeOf(rowValues) == 0) {
            return values;
        }
        if (ColumnDescriptor.sizeOf(values) == 0) {
            return rowValues;
        }
        if (values instanceof Collection<?> collection) {
            ((Collection<Object>) collection).addAll((Collection<?>) rowValues);
            return values;
        }
        var length = Array.getLength(values);
        var rowLength = Array.getLength(rowValues);
        var all = Array.newInstance(rowValues.getClass().getComponentType(), length + rowLength);
        System.arraycopy(values, 0, all, 0, length);
        System.arraycopy(rowValues, 0, all, length, rowLength);
        return all;
    }

    private Object createLiteral() throws OpenLCompilationException {
        Class<?> type = dataModel.getInstanceClass();
        if (type != null && type.isArray()) {
            var dim = 0;
            while (type.isArray()) {
                type = type.getComponentType();
                dim++;
            }
            return Array.newInstance(type, new int[dim]);
        }
        Object literal;
        try {
            literal = dataModel.newInstance();
        } catch (RuntimeException e) {
            if (Arrays.stream(dataModel.getDescriptors()).allMatch(descriptor -> descriptor.getField() == null)) {
                // no column is loaded, and the errors of the header tell why
                return null;
            }
            throw new OpenLCompilationException("Cannot create an instance of '%s'.".formatted(
                    dataModel.getType().getDisplayName(INamedThing.SHORT)), e);
        }
        if (literal == null) {
            throw new OpenLCompilationException(
                    "Cannot create an instance of '%s'.".formatted(dataModel.getName()));
        }
        return literal;
    }

    /**
     * Loads a row of the table into an object. The columns of the multi-row groups take every line of the row, as the
     * rows of a Data table do.
     *
     * @return the state of the multi-row elements the row defined
     */
    private DatatypeArrayMultiRowElementContext processRow(OpenlToolAdaptor openlAdapter,
                                                           List<ColumnGroup> multiRowGroups,
                                                           int startRow,
                                                           int rowNum) throws OpenLCompilationException {

        var constructor = isConstructor();
        Object literal = null;

        var rowIndex = rowNum - startRow;

        if (!constructor) {
            literal = createLiteral();
            addToRowIndex(rowIndex, literal);
        }

        var env = openlAdapter.getOpenl().getVm().getRuntimeEnv();
        var context = new DatatypeArrayMultiRowElementContext();
        env.pushLocalFrame(new Object[]{context});
        populateMultiRowGroups(literal, multiRowGroups, openlAdapter, env, rowNum);
        var hasError = false;
        Set<String> fieldWithValue = new HashSet<>();
        if (Objects.equals(tableSyntaxNode.getType(), XlsNodeTypes.XLS_TEST_METHOD.toString())) {
            hasError = Arrays.stream(dataModel.getDescriptors()).anyMatch(m -> m.getName().startsWith(TestMethodHelper.EXPECTED_ERROR));
            fieldWithValue = Arrays.stream(dataModel.getDescriptors())
                    .filter(d -> {
                        var lTable = logicalTable.getSubtable(d.getColumnIdx(), rowNum, 1, 1);
                        var hasField = d.getField() != null;
                        var severalCells = !(lTable.getHeight() == 1 && lTable.getWidth() == 1);
                        var nonEmptyResCell = hasField
                                && (severalCells || lTable.getCell(0, 0).getStringValue() != null);
                        return nonEmptyResCell && d.getField().getName().startsWith(TestMethodHelper.EXPECTED_RESULT_NAME)
                                && d.getField() instanceof FieldChain fieldChain && fieldChain.getOwnerPath() != null;
                    })
                    .map(d -> ((FieldChain) d.getField()).getOwnerPath())
                    .collect(Collectors.toSet());
        }
        for (ColumnDescriptor columnDescriptor : dataModel.getDescriptors()) {
            if (columnDescriptor.isExpectedElements()
                    || !multiRowGroups.isEmpty() && isMultiRowColumn(columnDescriptor)) {
                continue;
            }
            var hasValue = columnDescriptor.getField() instanceof FieldChain fieldChain
                    && fieldWithValue.contains(fieldChain.getOwnerPath());
            literal = processColumn(columnDescriptor, openlAdapter, constructor, rowNum, literal, env, hasError, hasValue);
        }
        if (literal != null) {
            populateExpectedElements(literal, context, openlAdapter, env, rowNum);
        }
        env.popLocalFrame();
        if (literal == null) {
            literal = dataModel.getType().nullObject();
        }

        var idx = rowNum - startRow;
        bindDataIndexWithTableRowNum(idx, rowNum);
        ArrayElements.set(dataArray, idx, literal);
        return context;
    }

    /**
     * Groups the columns that define the elements of collections in several lines of a row. The columns of a group
     * define the same object, and the groups follow the depth of their objects.
     *
     * <p>The columns of the expected result and the expected error are not grouped. A table without other columns, or
     * one that calls a constructor, has no groups.
     */
    private List<ColumnGroup> getMultiRowGroups() {
        if (isConstructor()) {
            return List.of();
        }
        return groupColumns(Table::isMultiRowColumn).stream().filter(group -> !group.columns().isEmpty()).toList();
    }

    static boolean isMultiRowColumn(ColumnDescriptor descriptor) {
        if (descriptor.getField() == null || descriptor.isReference() || !descriptor.isSupportMultirows()) {
            return false;
        }
        // the columns before a multi-row column support multiple rows too, the expected ones included
        return !descriptor.isExpected();
    }

    private List<ColumnDescriptor> expectedElementColumns() {
        return Arrays.stream(dataModel.getDescriptors()).filter(ColumnDescriptor::isExpectedElements).toList();
    }

    /**
     * Populates the elements of the collections the expected result names without an index, as {@link ExpectedElements}
     * tells them apart. They take the place of the default elements of the collection.
     *
     * <p>A blank cell expects no value in the field, whatever the default value of the field is. The references of the
     * row resolve later, in the same elements.
     */
    private void populateExpectedElements(Object literal,
                                          DatatypeArrayMultiRowElementContext context,
                                          OpenlToolAdaptor openlAdapter,
                                          IRuntimeEnv env,
                                          int rowNum) {
        var columns = expectedElementColumns().stream()
                .map(descriptor -> new ExpectedElements.Column(descriptor,
                        linesOf(descriptor, rowNum, 1),
                        isElementPerCell(descriptor, valuesOf(descriptor, rowNum, 1))))
                .toList();
        if (columns.isEmpty()) {
            return;
        }
        context.setExpectedElements(ExpectedElements.read(columns));
        env.pushThis(literal);
        try {
            for (var column : columns) {
                if (!column.descriptor().isPrimaryKey()) {
                    populateExpectedColumn(literal, column, context, openlAdapter, env);
                }
            }
            ExpectedElements.clearCollectionsWithoutElements(columns, literal, context, env);
        } finally {
            env.popThis();
        }
    }

    private static void populateExpectedColumn(Object literal,
                                               ExpectedElements.Column column,
                                               DatatypeArrayMultiRowElementContext context,
                                               OpenlToolAdaptor openlAdapter,
                                               IRuntimeEnv env) {
        var descriptor = column.descriptor();
        var lines = context.getExpectedElements(column.collections().getLast());
        Object value = null;
        for (var line = 0; line < lines.indexes().length; line++) {
            if (lines.indexes()[line] < 0) {
                continue;
            }
            context.setRow(line);
            var starts = lines.starts()[line];
            // a reference gives its value later, when the other tables are loaded
            var lineValue = !descriptor.isReference() && line < column.cells().getHeight()
                    ? expectedValue(descriptor, column.cells(), line, starts, openlAdapter) : null;
            value = nextExpectedValue(descriptor, starts ? null : value, lineValue);
            if (starts || lineValue != null) {
                descriptor.setExpectedValue(literal, value, env);
            }
        }
    }

    /** The value of a line of an element. An element that starts inside a merged cell takes the value of the cell. */
    private static @Nullable Object expectedValue(ColumnDescriptor descriptor,
                                                  IGridTable cells,
                                                  int line,
                                                  boolean starts,
                                                  OpenlToolAdaptor openlAdapter) {
        return starts ? descriptor.parseCellValue(lineOf(cells, line, cells.getWidth()), openlAdapter)
                : lineValue(descriptor, cells, line, openlAdapter);
    }

    private static @Nullable Object nextExpectedValue(ColumnDescriptor descriptor,
                                                      @Nullable Object value,
                                                      @Nullable Object lineValue) {
        if (descriptor.isValuesAnArray()) {
            return appendValues(value, lineValue);
        }
        return lineValue == null ? value : lineValue;
    }

    /**
     * Populates the object of a row by the multi-row groups, comparing the lines of the row as a Data table compares
     * the lines of a record.
     *
     * <p>The references of the row resolve later. They start from the state of a row whose lines differ, as without
     * the groups.
     */
    private void populateMultiRowGroups(@Nullable Object literal,
                                        List<ColumnGroup> multiRowGroups,
                                        OpenlToolAdaptor openlAdapter,
                                        IRuntimeEnv env,
                                        int rowNum) {
        if (multiRowGroups.isEmpty()) {
            return;
        }
        var context = (DatatypeArrayMultiRowElementContext) env.getLocalFrame()[0];
        env.pushThis(literal);
        try {
            for (var group : multiRowGroups) {
                parseRowsAndPopulateLiteral(literal, group, openlAdapter, env, rowNum, 1);
            }
        } finally {
            env.popThis();
            context.setRowValueIsTheSameAsPrevious(false);
        }
    }

    private void bindDataIndexWithTableRowNum(Integer idx, Integer rowNum) {
        if (dataIdxToTableRowNum == null) {
            dataIdxToTableRowNum = new HashMap<>();
        }
        dataIdxToTableRowNum.put(idx, rowNum);
    }

    // A column value loads with its descriptor, the row and the state of the row being built.
    @SuppressWarnings("java:S107")
    private Object processColumn(ColumnDescriptor columnDescriptor,
                                 OpenlToolAdaptor openlAdapter,
                                 boolean constructor,
                                 int rowNum,
                                 Object literal,
                                 IRuntimeEnv env, boolean hasError, boolean hasValue) {

        if (columnDescriptor != null && !columnDescriptor.isReference()) {
            if (constructor) {
                literal = columnDescriptor.getLiteral(dataModel.getType(),
                        logicalTable.getSubtable(columnDescriptor.getColumnIdx(), rowNum, 1, 1),
                        openlAdapter);
            } else {
                var lTable = logicalTable.getSubtable(columnDescriptor.getColumnIdx(), rowNum, 1, 1);
                if (!(lTable.getHeight() == 1 && lTable.getWidth() == 1) || lTable.getCell(0, 0)
                        .getStringValue() != null) { // EPBDS-6104. For empty values should be used data type default value.
                    return columnDescriptor.populateLiteral(literal, lTable, openlAdapter, env, false);
                } else if (columnDescriptor.getField() != null && columnDescriptor.getField().getName().startsWith(TestMethodHelper.EXPECTED_RESULT_NAME)
                        && !columnDescriptor.isValuesAnArray() && !hasError && hasValue) {
                    return columnDescriptor.populateLiteral(literal, lTable, openlAdapter, env, true);
                }
            }
        }

        return literal;
    }

    @Override
    public synchronized void setPrimaryIndexKey(int row, String value) {
        if (primaryIndexMap == null) {
            primaryIndexMap = new HashMap<>();
        }
        var oldRow = primaryKeyRows.putIfAbsent(value, row);
        if (oldRow != null && row != oldRow) {
            duplicatedKeyRows.put(row, value);
            return;
        }
        var previous = primaryIndexMap.put(row, value);
        if (previous != null && !previous.equals(value)) {
            // the row gave up its previous key, so another row may take it
            primaryKeyRows.remove(previous, row);
        }
    }

    @Override
    public Object findObject(int columnIndex, String skey, IBindingContext cxt) {
        return Optional.ofNullable(dataModel.getDescriptor(columnIndex))
                .map(descriptor -> descriptor.getUniqueIndex(this, columnIndex, cxt).get(skey))
                .map(found -> ArrayElements.get(dataArray, found))
                .orElse(null);
    }

    @Override
    public @Nullable ICell findKeyCell(int columnIndex, String key) {
        var index = Optional.ofNullable(dataModel.getDescriptor(columnIndex))
                .map(ColumnDescriptor::getBuiltUniqueIndex)
                .map(keys -> keys.get(key));
        return index.map(found -> logicalTable.getSubtable(columnIndex, firstRowOf(found), 1, 1)
                        .getSource()
                        .getCell(0, 0))
                .orElse(null);
    }

    private void addToRowIndex(int rowIndex, Object target) {
        if (rowIndexMap == null) {
            rowIndexMap = new BiMap<>();
        }
        rowIndexMap.put(rowIndex, target);
    }

    /**
     * @return Start row for data rows from Data_With_Titles rows. It depends on if table has or no column title row.
     */
    private int getStartRowForData() {
        if (dataModel.hasColumnTitleRow()) {
            return 1;
        }

        return 0;
    }

    private boolean isConstructor() {
        return Arrays.stream(dataModel.getDescriptors()).anyMatch(ColumnDescriptor::isConstructor);
    }

    /**
     * Returns the index of the element of each collection that each line of a record defined.
     *
     * @param index the index of the record in the data of the table
     * @return the indexes of the lines by the path of the collection from the root object, {@code -1} for a line that
     *         defined no element of it; {@code null} when the table defines no element in several lines or its data
     *         was not loaded
     */
    @Nullable Map<String, int[]> elementIndexesOf(int index) {
        return elementIndexes == null || elementIndexes.isEmpty() ? null : elementIndexes.get(index);
    }

    /**
     * The index of the element of each given collection that a line of a record defined.
     *
     * @return the indexes, from the outer collection, or {@code null} when the line defined no element of one of them
     */
    static @Nullable List<Integer> elementPathOf(List<String> collections,
                                                 @Nullable Map<String, int[]> indexes,
                                                 int line) {
        var path = new ArrayList<Integer>(collections.size());
        for (var collection : collections) {
            var lines = indexes == null ? null : indexes.get(collection);
            if (lines == null || line >= lines.length || lines[line] < 0) {
                return null;
            }
            path.add(lines[line]);
        }
        return path;
    }

    @Override
    public Map<List<Integer>, List<ICell>> elementCellsOf(ColumnDescriptor column, int testCase) {
        var collections = column.getElementCollections();
        var indexes = elementIndexesOf(testCase);
        var lines = linesOf(column, firstRowOf(testCase), 1);
        var cells = new HashMap<List<Integer>, Map<Long, ICell>>();
        for (var line = 0; line < lines.getHeight(); line++) {
            var path = elementPathOf(collections, indexes, line);
            for (var position = 0; path != null && position < lines.getWidth(); position++) {
                var cell = lines.getCell(position, line).getTopLeftCellFromRegion();
                if (StringUtils.isNotBlank(cell.getStringValue())) {
                    cells.computeIfAbsent(path, k -> new LinkedHashMap<>()).putIfAbsent(originKey(cell), cell);
                }
            }
        }
        var cellsByElement = HashMap.<List<Integer>, List<ICell>>newHashMap(cells.size());
        cells.forEach((path, ofElement) -> cellsByElement.put(path, List.copyOf(ofElement.values())));
        return cellsByElement;
    }

    /** Tells a cell from the others: the lines of a merged cell give the same key for its top left cell. */
    static long originKey(ICell cell) {
        return ((long) cell.getAbsoluteRow() << 32) | cell.getAbsoluteColumn();
    }

    /**
     * Returns the first row of a record in the rows of the data of the table, its title row first.
     *
     * @param index the index of the record in the data of the table
     */
    @Override
    public int firstRowOf(int index) {
        return dataIdxToTableRowNum.get(index);
    }

    private DatatypeArrayMultiRowElementContext getCachedContext(int i) {
        if (dataContextCache == null || dataContextCache.isEmpty()) {
            return null;
        }
        return dataContextCache.get(i);
    }
}
