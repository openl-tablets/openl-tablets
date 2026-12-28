package org.openl.rules.testmethod;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import lombok.Getter;
import lombok.Setter;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.jspecify.annotations.Nullable;

import org.openl.binding.BindingDependencies;
import org.openl.rules.binding.RulesBindingDependencies;
import org.openl.rules.calc.Spreadsheet;
import org.openl.rules.calc.SpreadsheetResult;
import org.openl.rules.calc.SpreadsheetStructureBuilder;
import org.openl.rules.data.CollectionElementWithMultiRowField;
import org.openl.rules.data.ColumnDescriptor;
import org.openl.rules.data.DataTableBindHelper;
import org.openl.rules.data.EachElementField;
import org.openl.rules.data.FieldChain;
import org.openl.rules.data.IDataBase;
import org.openl.rules.data.ITable;
import org.openl.rules.data.ITableModel;
import org.openl.rules.data.PrecisionFieldChain;
import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.method.ExecutableRulesMethod;
import org.openl.rules.method.ITablePropertiesMethod;
import org.openl.rules.table.properties.ITableProperties;
import org.openl.rules.testmethod.result.Tolerance;
import org.openl.rules.types.OpenMethodDispatcher;
import org.openl.syntax.impl.IdentifierNode;
import org.openl.types.IMemberMetaInfo;
import org.openl.types.IModuleInfo;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.IOpenMethod;
import org.openl.types.IOpenMethodHeader;
import org.openl.types.impl.CollectionElementField;
import org.openl.types.impl.CollectionType;
import org.openl.types.impl.DynamicObject;
import org.openl.types.impl.ExecutableMethod;
import org.openl.types.impl.ThisField;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.ClassUtils;
import org.openl.util.StringUtils;
import org.openl.vm.IRuntimeEnv;

/**
 * The method of a Test or a Run table: it runs the test cases of the table against the tested method.
 *
 * <p>It is a method of the module with the properties of its table, but not a rule: its table is a Data table of test
 * cases. A call of it is not traced and takes no arguments to check.
 *
 * <p>A module compiled for the execution has no such method: Test and Run tables are skipped there.
 */
public class TestSuiteMethod extends ExecutableMethod implements ITablePropertiesMethod, IModuleInfo {

    private static final Pattern DASH_SEPARATOR = Pattern.compile("\\s-\\s");
    @Getter
    private final TestMethodBoundNode boundNode;
    @Getter
    @Setter
    private String moduleName;
    @Getter
    private final IOpenMethod testedMethod;
    private TestDescription[] tests;
    private Map<String, Integer> indexes;
    @Getter
    private final boolean runMethod;
    private DynamicObject[] testObjects;
    private final IDataBase db;
    private ITableModel dataModel;
    /**
     * The tolerances of the figures the expected values are written with, by test case and by column.
     */
    private List<Map<Integer, Tolerance>> writtenTolerances = List.of();
    private TestSuiteMethod originalTestSuiteMethod;

    public TestSuiteMethod(IOpenMethod testedMethod, IOpenMethodHeader header, TestMethodBoundNode boundNode) {
        super(header);

        this.boundNode = boundNode;
        this.db = boundNode.getDataBase();
        this.testedMethod = testedMethod;
        runMethod = XlsNodeTypes.XLS_RUN_METHOD.toString().equals(boundNode.getTableSyntaxNode().getType());
    }

    public TestSuiteMethod(IOpenMethod testedMethod, TestSuiteMethod target) {
        super(target.getHeader());
        this.boundNode = target.getBoundNode();
        this.db = target.db;
        this.testedMethod = testedMethod;
        this.runMethod = target.isRunMethod();
        this.testObjects = target.getTestObjects();
        this.dataModel = target.getDataModel();
        this.writtenTolerances = target.writtenTolerances;
        this.originalTestSuiteMethod = target.originalTestSuiteMethod != null ? target.originalTestSuiteMethod : target;
    }

    public TestSuiteMethod getOriginalTestSuiteMethod() {
        return originalTestSuiteMethod != null ? originalTestSuiteMethod : this;
    }

    private TestDescription[] initTestsAndIndexes() {
        var testCaseObjects = getTestObjects();
        TestDescription[] testDescriptions = new TestDescription[testCaseObjects.length];
        indexes = HashMap.newHashMap(testDescriptions.length);
        var methodUnderTest = getTestedMethod();
        var fieldsToTest = new ArrayList<IOpenField>();
        var errorFieldsToTest = new ArrayList<IOpenField>();
        createFieldsToTest(fieldsToTest, errorFieldsToTest, methodUnderTest, getDataModel(), getTablePrecision());

        for (var i = 0; i < testDescriptions.length; i++) {
            testDescriptions[i] = new TestDescription(methodUnderTest,
                    testCaseObjects[i],
                    fieldsToTest,
                    errorFieldsToTest,
                    getDataModel(),
                    db);
            testDescriptions[i].setIndex(i);
            if (!writtenTolerances.isEmpty()) {
                testDescriptions[i].setWrittenTolerances(writtenTolerances.get(i));
            }
            indexes.put(testDescriptions[i].getId(), i);
        }
        return testDescriptions;
    }

    public synchronized int[] getIndices(String ids) {
        if (tests == null) {
            this.tests = initTestsAndIndexes();
        }
        var result = new TreeSet<Integer>();

        for (var range : StringUtils.split(Objects.requireNonNull(ids, "ids cannot be null"), ',')) {
            var index = indexes.get(range);
            if (index != null) {
                result.add(index);
            } else {
                addRangeIndices(result, range, StringUtils.split(range, '-'));
            }
        }
        return result.stream().mapToInt(Integer::intValue).toArray();
    }

    /**
     * Adds the indexes of the test cases from the first to the last one of a range, e.g. {@code 1 - 3}.
     *
     * @param tokens the range split at every dash
     * @throws IllegalArgumentException when an edge of the range is not an id of a test case
     */
    private void addRangeIndices(Set<Integer> result, String v, String[] tokens) {
        if (tokens.length == 0) {
            // Dashes and nothing else: the case named by a dash alone was found above, so nothing is named.
            throw unknownCase(v);
        }
        var edges = tokens.length > 2 ? DASH_SEPARATOR.split(v) : tokens;
        var startIndex = requireIndex(edges[0].trim());
        var endIndex = requireIndex(edges[edges.length - 1].trim());

        for (var i = startIndex; i <= endIndex; i++) {
            result.add(i);
        }
    }

    /**
     * The index of the test case with the given id.
     *
     * @throws IllegalArgumentException when no test case has the id
     */
    private int requireIndex(String id) {
        var index = indexes.get(id);
        if (index == null) {
            throw unknownCase(id);
        }
        return index;
    }

    private static IllegalArgumentException unknownCase(String id) {
        return new IllegalArgumentException("Test case '%s' is not found.".formatted(id));
    }

    @Override
    public BindingDependencies getDependencies() {
        var bindingDependencies = new RulesBindingDependencies();

        updateDependency(bindingDependencies);

        return bindingDependencies;
    }

    private void updateDependency(BindingDependencies bindingDependencies) {
        var methodUnderTest = getTestedMethod();
        if (methodUnderTest instanceof ExecutableRulesMethod || methodUnderTest instanceof OpenMethodDispatcher) {
            bindingDependencies.addMethodDependency(methodUnderTest, getBoundNode());
        }
    }

    public int getNumberOfTestsCases() {
        return getTestObjects().length;
    }

    @Override
    public String getSourceUrl() {
        return getSyntaxNode().getUri();
    }

    public DynamicObject[] getTestObjects() {
        initializeTestData();
        return testObjects;
    }

    public synchronized TestDescription[] getTests() {
        if (tests == null) {
            this.tests = initTestsAndIndexes();
        }
        return tests;
    }

    public TestDescription getTest(int numberOfTest) {
        return getTests()[numberOfTest];
    }

    public String getColumnDisplayName(String columnTechnicalName) {
        var columnIndex = getColumnIndex(columnTechnicalName);
        return getColumnDisplayName(columnIndex);
    }

    public int getColumnIndex(String columnName) {
        var descriptors = getDataModel().getDescriptors();
        for (ColumnDescriptor descriptor : descriptors) {
            if (descriptor == null) {
                continue;
            }
            if (descriptor.getName().equals(columnName)) {
                return descriptor.getColumnIdx();
            }
        }

        return -1;
    }

    public String getColumnName(int index) {
        if (index >= 0) {
            var descriptor = getDataModel().getDescriptor(index);
            return descriptor == null ? null : descriptor.getName();
        }
        return null;
    }

    public String getColumnDisplayName(int index) {
        if (index >= 0) {
            var descriptor = getDataModel().getDescriptor(index);
            return descriptor == null ? null : descriptor.getDisplayName();
        }
        return null;
    }

    /** Whether a column only tells the expected elements of a collection apart, such as {@code _res_.items._PK_}. */
    boolean isKeyOfExpectedElement(int index) {
        var descriptor = getDataModel().getDescriptor(index);
        return descriptor != null && isKeyOfExpectedElement(descriptor);
    }

    private static boolean isKeyOfExpectedElement(ColumnDescriptor descriptor) {
        return descriptor.isPrimaryKey() && descriptor.isExpected();
    }

    public int getColumnsCount() {
        return getDataModel().getColumnCount();
    }

    /**
     * Runs all the test cases of the table.
     *
     * @param params ignored: a test table takes no arguments
     */
    @Override
    public TestUnitsResults invoke(Object target, Object[] params, IRuntimeEnv env) {
        return new TestSuite(this).invoke(target, env);
    }

    @Override
    public Map<String, Object> getProperties() {
        return getMethodProperties().getAllProperties();
    }

    @Override
    public ITableProperties getMethodProperties() {
        return getSyntaxNode().getTableProperties();
    }

    @Override
    public IMemberMetaInfo getInfo() {
        return this;
    }

    @Override
    public TableSyntaxNode getSyntaxNode() {
        return boundNode.getTableSyntaxNode();
    }

    /**
     * Tells whether the test table checks the tested method.
     * <p>
     * A test case checks it when it defines {@link TestMethodHelper#EXPECTED_RESULT_NAME},
     * {@link TestMethodHelper#EXPECTED_ERROR} or a spreadsheet cell value. A test case of a spreadsheet always checks
     * it.
     *
     * @return true if any test case checks the tested method
     */
    public boolean hasChecks() {
        for (var i = 0; i < getNumberOfTestsCases(); i++) {
            if (getTest(i).isExpectedResultDefined() || getTest(i)
                    .isExpectedErrorDefined() || containsFieldsForSprCellTests(
                    getTest(i).getTestObject().getFieldValues().keySet()) || testedMethod instanceof Spreadsheet) {
                return true;
            }
        }

        return false;
    }

    private boolean containsFieldsForSprCellTests(Set<String> fieldNames) {
        for (String fieldName : fieldNames) {
            if (fieldName.startsWith(SpreadsheetStructureBuilder.DOLLAR_SIGN)) {
                return true;
            }
        }
        return false;
    }

    public ITableModel getDataModel() {
        initializeTestData();
        return dataModel;
    }

    private synchronized void initializeTestData() {
        if (dataModel == null) {
            testObjects = (DynamicObject[]) getBoundNode().getField().getData();
            var table = getBoundNode().getTable();
            writtenTolerances = readWrittenTolerances(table, testObjects.length, getTablePrecision());
            // the data model is set last: it marks the test data as read
            dataModel = table.getDataModel();
        }
    }

    private @Nullable Tolerance getTablePrecision() {
        var precision = getMethodProperties().getPrecision();
        return precision == null ? null : Tolerance.of(precision);
    }

    /**
     * Reads the figures the expected values are written with, in the columns whose precision takes them.
     *
     * @return the tolerances of the written figures by test case and by column, or an empty list when no column takes
     *         them
     */
    private static List<Map<Integer, Tolerance>> readWrittenTolerances(ITable table,
                                                                      int testCases,
                                                                      @Nullable Tolerance tablePrecision) {
        var dataModel = table.getDataModel();
        var columns = IntStream.range(0, dataModel.getColumnCount())
                .filter(colNum -> takesWrittenFigures(dataModel.getDescriptor(colNum), tablePrecision))
                .toArray();
        if (columns.length == 0) {
            return List.of();
        }
        // one formatter for the table: it caches the number formats it reads
        var formatter = new DataFormatter(Locale.US);
        var result = new ArrayList<Map<Integer, Tolerance>>(testCases);
        for (var i = 0; i < testCases; i++) {
            result.add(readRowTolerances(table, i, columns, formatter));
        }
        return result;
    }

    private static Map<Integer, Tolerance> readRowTolerances(ITable table,
                                                             int testCase,
                                                             int[] columns,
                                                             DataFormatter formatter) {
        var tolerances = new HashMap<Integer, Tolerance>();
        for (var colNum : columns) {
            var figures = readFigures(table, testCase, table.getDataModel().getDescriptor(colNum), formatter);
            if (figures != null) {
                tolerances.put(colNum, figures);
            }
        }
        return tolerances;
    }

    /**
     * Reads the figures of the expected value of a test case, or of the expected value of each element when the column
     * names a collection without an index.
     */
    private static @Nullable Tolerance readFigures(ITable table,
                                                   int testCase,
                                                   ColumnDescriptor descriptor,
                                                   DataFormatter formatter) {
        if (!descriptor.isExpectedElements()) {
            // a test case of several rows has the expected value in its first row
            var cells = table.getData().getSubtable(descriptor.getColumnIdx(), table.firstRowOf(testCase), 1, 1);
            return WrittenFigures.figuresOf(cells.getSource().getCell(0, 0), formatter);
        }
        return WrittenFigures.figuresOfElements(table.elementCellsOf(descriptor, testCase),
                descriptor.isValuesAnArray(),
                formatter);
    }

    private static boolean takesWrittenFigures(@Nullable ColumnDescriptor descriptor,
                                               @Nullable Tolerance tablePrecision) {
        if (descriptor == null) {
            return false;
        }
        var nodes = descriptor.getFieldChainTokens();
        return nodes.length > 0 && nodes[0].getIdentifier().startsWith(TestMethodHelper.EXPECTED_RESULT_NAME)
                && DataTableBindHelper.getColumnPrecision(nodes, tablePrecision) instanceof Tolerance.ExpectedFigures;
    }

    private static void createFieldsToTest(List<IOpenField> fieldsToTest,
                                           List<IOpenField> errorFieldsToTest,
                                           IOpenMethod testedMethod,
                                           ITableModel dataModel,
                                           @Nullable Tolerance testTablePrecision) {
        for (var colNum = 0; colNum < dataModel.getColumnCount(); colNum++) {
            var columnDescriptor = dataModel.getDescriptor(colNum);
            if (columnDescriptor != null && !isKeyOfExpectedElement(columnDescriptor)) {
                var nodes = columnDescriptor.getFieldChainTokens();
                var firstNode = nodes.length == 0 ? "" : nodes[0].getIdentifier();
                if (firstNode.startsWith(TestMethodHelper.EXPECTED_RESULT_NAME)) {
                    addFieldsToTest(fieldsToTest,
                            testedMethod.getType(),
                            columnDescriptor,
                            nodes,
                            DataTableBindHelper.getColumnPrecision(nodes, testTablePrecision),
                            colNum);
                } else if (firstNode.startsWith(TestMethodHelper.EXPECTED_ERROR)) {
                    addFieldsToTest(errorFieldsToTest,
                            new UserErrorOpenClass(),
                            columnDescriptor,
                            nodes,
                            DataTableBindHelper.getColumnPrecision(nodes, testTablePrecision),
                            colNum);
                }
                // skip empty, non-'_res_' and non-'_error_' columns
            }
        }
    }

    /**
     * Adds the fields of the result that a column of the expected result or of the expected error checks.
     */
    private static void addFieldsToTest(List<IOpenField> toAdd,
                                        IOpenClass resultType,
                                        ColumnDescriptor columnDescriptor,
                                        IdentifierNode[] nodes,
                                        @Nullable Tolerance fieldPrecision,
                                        int column) {
        if (DataTableBindHelper.hasPrecision(nodes)) {
            nodes = ArrayUtils.remove(nodes, nodes.length - 1);
        }
        IOpenField[] fieldSequence;
        var boundFields = boundFields(columnDescriptor, nodes);
        var resIsCollection = isElementAccess(nodes[0], boundFields[0]);
        var startIndex = 0;
        var currentType = resultType;

        if (resIsCollection) {
            startIndex = 1;
            fieldSequence = new IOpenField[nodes.length];
            var arrayField = new ThisField(resultType);
            IOpenField arrayAccessField = createCollectionElementField(arrayField, nodes[0], boundFields[0]);
            if (arrayAccessField == null) {
                return;
            }
            currentType = getNextType(arrayAccessField, true);
            fieldSequence[0] = arrayAccessField;
        } else {
            fieldSequence = new IOpenField[nodes.length - 1];
        }
        int i;
        for (i = startIndex; i < fieldSequence.length; i++) {
            var isCollection = isElementAccess(nodes[i + 1 - startIndex], boundFields[i + 1 - startIndex]);
            fieldSequence[i] = findField(currentType,
                    nodes[i + 1 - startIndex],
                    isCollection,
                    boundFields[i + 1 - startIndex]);
            if (fieldSequence[i] == null) {
                break;
            }
            currentType = getNextType(fieldSequence[i], isCollection);
        }
        if (i == 0 || i == fieldSequence.length) {
            addFieldSequence(toAdd, resultType, columnDescriptor, fieldSequence, currentType, fieldPrecision, column);
        }
    }

    /**
     * Returns the fields the binding of the column resolved for the names of its path, one for each name, or none when
     * they do not match the names.
     */
    private static @Nullable IOpenField[] boundFields(ColumnDescriptor columnDescriptor, IdentifierNode[] nodes) {
        var fields = columnDescriptor.getPathFields();
        return fields.length == nodes.length ? fields : new IOpenField[nodes.length];
    }

    /**
     * Returns the types of the elements an access such as {@code _res_[0][1]} reaches, the outermost first, as the
     * binding of the column resolved them, like the type declared in {@code myList[0]: Item} or the type a table
     * collects. A type is {@code null} where the binding resolved none.
     */
    private static @Nullable IOpenClass[] boundElementTypes(@Nullable IOpenField bound, int count) {
        var types = new IOpenClass[count];
        var field = bound;
        for (var i = count - 1; i >= 0 && field instanceof CollectionElementField element; i--) {
            types[i] = element.getType();
            field = element.getField();
        }
        return types;
    }

    /**
     * A map or a collection is compared as a whole: its getters, such as {@code isEmpty()}, are not its content.
     */
    private static boolean isMapOrCollection(IOpenClass type) {
        var instanceClass = type.getInstanceClass();
        return instanceClass != null
                && (Map.class.isAssignableFrom(instanceClass) || Collection.class.isAssignableFrom(instanceClass));
    }

    private static void addFieldSequence(List<IOpenField> toAdd,
                                         IOpenClass resultType,
                                         ColumnDescriptor columnDescriptor,
                                         IOpenField[] fieldSequence,
                                         IOpenClass currentType,
                                         @Nullable Tolerance fieldPrecision,
                                         int column) {
        if (fieldSequence.length == 0 && columnDescriptor.isReference()) {
            if (resultType.isSimple() || resultType.isArray() || isMapOrCollection(resultType)) {
                toAdd.add(new ThisField(resultType));
            } else {
                toAdd.addAll(resultType.getFields());
            }
        } else {
            if (fieldSequence.length == 0) {
                fieldSequence = new IOpenField[]{new ThisField(resultType)};
            }
            if (fieldPrecision != null) {
                toAdd.add(new PrecisionFieldChain(currentType, fieldSequence, fieldPrecision, column));
            } else {
                addFieldChain(toAdd, currentType, fieldSequence);
            }
        }
    }

    /**
     * Adds the chain of the fields, or the only field. Nothing is added when a field is missing.
     */
    private static void addFieldChain(List<IOpenField> toAdd, IOpenClass currentType, IOpenField[] fieldSequence) {
        if (fieldSequence.length > 1) {
            var hasNull = false;
            for (IOpenField field : fieldSequence) {
                if (field == null) {
                    hasNull = true;
                    break;
                }
            }
            if (!hasNull) {
                toAdd.add(new FieldChain(currentType, fieldSequence));
            }
        } else {
            var field = fieldSequence[0];
            if (field != null) {
                toAdd.add(field);
            }
        }
    }

    /**
     * Finds a field of the type, or an element of a collection field of it. A field that is not found is searched in
     * the spreadsheet result type when the field name looks like a spreadsheet cell reference.
     */
    private static IOpenField findField(IOpenClass currentType,
                                        IdentifierNode node,
                                        boolean isCollection,
                                        @Nullable IOpenField bound) {
        var identifier = node.getIdentifier();
        if (isCollection) {
            var arrayField = currentType
                    .getField(DataTableBindHelper.getCollectionName(node));
            // Try process field as SpreadsheetResult
            if (arrayField == null && currentType.equals(JavaOpenClass.OBJECT) && StringUtils
                    .matches(DataTableBindHelper.SPREADSHEETRESULT_FIELD_PATTERN, identifier)) {
                IOpenClass spreadsheetResultOpenClass = JavaOpenClass.getOpenClass(SpreadsheetResult.class);
                arrayField = spreadsheetResultOpenClass
                        .getField(DataTableBindHelper.getCollectionName(node));
            }
            if (arrayField != null) {
                return createCollectionElementField(arrayField, node, bound);
            }
            return null;
        }
        var field = currentType.getField(identifier);
        if (field == null && StringUtils
                .matches(DataTableBindHelper.SPREADSHEETRESULT_FIELD_PATTERN, identifier)) {
            // Try process field as SpreadsheetResult
            IOpenClass spreadsheetResultOpenClass = JavaOpenClass.getOpenClass(SpreadsheetResult.class);
            var openField = spreadsheetResultOpenClass.getField(identifier);
            if (openField != null) {
                field = openField;
            }
        }
        return field;
    }

    /**
     * Creates the field of a collection element: by the key for a map, and by the index otherwise. Each further index
     * addresses an element of that element, like {@code _res_[0][1]}. Each element is of the type the binding of the
     * column resolved for it, like the type declared in {@code myList[0]: Item} or the type the tested table collects,
     * and of the component type of its collection otherwise. A collection named without an index gives a field that
     * stands for each of its elements.
     *
     * @param bound the field the binding of the column resolved for the same name, if any
     * @return {@code null} when an index is not a number or an element is not a collection, which the binding of the
     * table has reported
     */
    private static @Nullable IOpenField createCollectionElementField(IOpenField arrayField,
                                                                     IdentifierNode node,
                                                                     @Nullable IOpenField bound) {
        if (bound instanceof CollectionElementWithMultiRowField) {
            return new EachElementField(arrayField, bound.getType());
        }
        var type = arrayField.getType();
        if (getCollectionType(type) == CollectionType.MAP) {
            // the key as the binding converted it to the key type of the tested table, such as a Long it collects by
            var key = bound instanceof CollectionElementField element && element.getMapKey() != null
                    ? element.getMapKey()
                    : DataTableBindHelper.getCollectionKey(node);
            return new CollectionElementField(arrayField, key, componentOf(type, boundElementTypes(bound, 1)[0]));
        }
        int[] indexes;
        try {
            indexes = DataTableBindHelper.getCollectionIndexes(node);
        } catch (NumberFormatException e) {
            return null;
        }
        var elementTypes = boundElementTypes(bound, indexes.length);
        @Nullable IOpenField arrayAccessField = arrayField;
        for (var i = 0; i < indexes.length && arrayAccessField != null; i++) {
            arrayAccessField = createIndexedElementField(arrayAccessField, indexes[i], elementTypes[i]);
        }
        return arrayAccessField;
    }

    private static @Nullable IOpenField createIndexedElementField(IOpenField collection,
                                                                  int index,
                                                                  @Nullable IOpenClass boundType) {
        var type = collection.getType();
        var elementType = componentOf(type, boundType);
        return elementType == null
                ? null
                : new CollectionElementField(collection, index, elementType, getCollectionType(type));
    }

    /** The type the binding resolved for the elements of a collection, or its component type when none is resolved. */
    private static IOpenClass componentOf(IOpenClass collectionType, @Nullable IOpenClass boundType) {
        return boundType != null ? boundType : collectionType.getComponentClass();
    }

    /**
     * Returns the type the next field of the chain belongs to: the component type of an array accessed by an element,
     * or the type of the field otherwise.
     */
    private static IOpenClass getNextType(IOpenField field, boolean isCollection) {
        if (field.getType().isArray() && isCollection) {
            return field.getType().getComponentClass();
        }
        return field.getType();
    }

    /** Whether a name of a path stands for the elements of a collection: one by its index or key, or each of them. */
    private static boolean isElementAccess(IdentifierNode node, @Nullable IOpenField bound) {
        return bound instanceof CollectionElementWithMultiRowField || isCollectionType(node.getIdentifier());
    }

    private static boolean isCollectionType(String identifier) {
        return StringUtils.matches(DataTableBindHelper.COLLECTION_ACCESS_BY_INDEX_PATTERN, identifier) || StringUtils
                .matches(DataTableBindHelper.COLLECTION_ACCESS_BY_KEY_PATTERN, identifier);
    }

    private static CollectionType getCollectionType(IOpenClass type) {
        Class<?> instanceClass = type.getInstanceClass();
        if (ClassUtils.isAssignable(instanceClass, List.class)) {
            return CollectionType.LIST;
        } else if (ClassUtils.isAssignable(instanceClass, Map.class)) {
            return CollectionType.MAP;
        }
        return CollectionType.ARRAY;
    }
}
