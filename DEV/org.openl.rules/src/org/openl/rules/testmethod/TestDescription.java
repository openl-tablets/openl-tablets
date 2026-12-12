package org.openl.rules.testmethod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.rules.cloner.Cloner;
import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.context.RulesRuntimeContextFactory;
import org.openl.rules.data.ColumnDescriptor;
import org.openl.rules.data.ForeignKeyColumnDescriptor;
import org.openl.rules.data.IDataBase;
import org.openl.rules.data.ITableModel;
import org.openl.rules.data.PrecisionFieldChain;
import org.openl.rules.testmethod.result.Tolerance;
import org.openl.syntax.impl.IdentifierNode;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.IOpenMethod;
import org.openl.types.impl.DynamicObject;
import org.openl.types.impl.ThisField;

@Slf4j
public class TestDescription {


    @Getter
    private final ParameterWithValueDeclaration[] executionParams;
    @Getter
    private final IOpenMethod testedMethod;
    @Getter
    private final DynamicObject testObject;
    @Getter
    @Setter
    private int index;
    @Getter
    private List<IOpenField> fields = new ArrayList<>();
    @Getter
    private List<IOpenField> errorFields = new ArrayList<>();
    /**
     * The tolerances of the figures the expected values are written with, by the column of the test table.
     */
    @Setter
    private Map<Integer, Tolerance> writtenTolerances = Map.of();

    public TestDescription(IOpenMethod testedMethod,
                           DynamicObject testObject,
                           List<IOpenField> fields,
                           List<IOpenField> errorFields,
                           ITableModel dataModel,
                           IDataBase db) {
        this.testedMethod = testedMethod;
        this.testObject = testObject;
        this.fields = fields;
        this.errorFields = errorFields;
        executionParams = initExecutionParams(testedMethod, testObject, db, dataModel);
    }

    public TestDescription(IOpenMethod testedMethod, IRulesRuntimeContext context, Object[] arguments, IDataBase db) {
        this.testedMethod = testedMethod;
        this.testObject = createTestObject(testedMethod, context, arguments);
        executionParams = initExecutionParams(testedMethod, testObject, db, null);
    }

    // Kept as an open refactoring task: it needs a design change beyond this cleanup.
    @SuppressWarnings("java:S1135")
    private static DynamicObject createTestObject(IOpenMethod testedMethod,
                                                  IRulesRuntimeContext context,
                                                  Object[] arguments) {
        // TODO should be created OpenClass like in TestSuiteMethod
        var testObj = new DynamicObject();
        if (context != null) {
            testObj.setFieldValue(TestMethodHelper.CONTEXT_NAME, context);
        }
        var signature = testedMethod.getSignature();
        for (var i = 0; i < signature.getNumberOfParameters(); i++) {
            var paramName = signature.getParameterName(i);
            testObj.setFieldValue(paramName, arguments[i]);
        }
        return testObj;
    }

    public Object[] getArguments() {
        Object[] args = new Object[executionParams.length];
        for (var i = 0; i < args.length; i++) {
            var value = executionParams[i].getValue();
            var oldClassLoader = Thread.currentThread().getContextClassLoader();
            try {
                if (value != null) {
                    Thread.currentThread().setContextClassLoader(value.getClass().getClassLoader());
                    try {
                        args[i] = Cloner.clone(value);
                    } catch (RuntimeException e) {
                        log.warn("Failed to clone an argument '{}' of '{}' type. Original argument will be used.",
                                executionParams[i].getName(), value.getClass().getName(), e);
                        args[i] = value;
                    }
                }
            } finally {
                Thread.currentThread().setContextClassLoader(oldClassLoader);
            }
        }
        return args;
    }

    private static ParameterWithValueDeclaration[] initExecutionParams(IOpenMethod testedMethod,
                                                                       DynamicObject testObject,
                                                                       IDataBase db,
                                                                       ITableModel dataModel) {
        ParameterWithValueDeclaration[] executionParams = new ParameterWithValueDeclaration[testedMethod.getSignature()
                .getNumberOfParameters()];
        for (var i = 0; i < executionParams.length; i++) {
            var paramName = testedMethod.getSignature().getParameterName(i);
            var paramValue = testObject.getFieldValue(paramName);
            var paramType = testedMethod.getSignature().getParameterType(i);

            IOpenField keyField = getKeyField(paramName, paramType, paramValue, db, dataModel);

            executionParams[i] = new ParameterWithValueDeclaration(paramName, paramValue, paramType, keyField);
        }
        return executionParams;
    }

    private Object getArgumentValue(String paramName) {
        return testObject.getFieldValue(paramName);
    }

    /**
     * Returns how far the returned value of a field may be from the expected one in this test case. A precision that
     * takes the significant figures of the expected value rounds at the last figure written in its cell.
     */
    @Nullable
    Tolerance getTolerance(IOpenField field) {
        return field instanceof PrecisionFieldChain chain
                ? writtenTolerances.getOrDefault(chain.getColumn(), chain.getTolerance())
                : null;
    }

    public boolean hasDescription() {
        return testObject.containsField(TestMethodHelper.DESCRIPTION_NAME);
    }

    public String getDescription() {
        return (String) getArgumentValue(TestMethodHelper.DESCRIPTION_NAME);
    }

    public boolean isExpectedResultDefined() {
        return testObject.containsField(TestMethodHelper.EXPECTED_RESULT_NAME)
                // When all test cases contain empty (null) expected value
                || testObject.getType() != null && testObject.getType()
                .getField(TestMethodHelper.EXPECTED_RESULT_NAME) != null;
    }

    public Object getExpectedResult() {
        return getArgumentValue(TestMethodHelper.EXPECTED_RESULT_NAME);
    }

    public boolean isExpectedErrorDefined() {
        return testObject.containsField(TestMethodHelper.EXPECTED_ERROR);
    }

    public Object getExpectedError() {
        return getArgumentValue(TestMethodHelper.EXPECTED_ERROR);
    }

    public boolean isRuntimeContextDefined() {
        return testObject.containsField(TestMethodHelper.CONTEXT_NAME);
    }

    public IRulesRuntimeContext getRuntimeContext() {
        var context = (IRulesRuntimeContext) getArgumentValue(TestMethodHelper.CONTEXT_NAME);

        if (context == null) {
            return RulesRuntimeContextFactory.buildRulesRuntimeContext();
        }

        try {
            // The context copies itself with every attribute, those a project declares included
            return context.clone();
        } catch (Exception e) {
            log.error("Failed to clone context. Original context will be used.", e);
            return context;
        }
    }

    /**
     * Returns an ID of the test case. The ID is get from _id_ column or generated on index base.
     */
    public String getId() {
        if (hasId()) {
            return String.valueOf(getArgumentValue(TestMethodOpenClass.ROW_ID));
        }
        return String.valueOf(index + 1);
    }

    public boolean hasId() {
        return testObject.containsField(TestMethodOpenClass.ROW_ID);
    }

    protected static IOpenField getKeyField(String paramName,
                                            IOpenClass type,
                                            Object value,
                                            IDataBase db,
                                            ITableModel dataModel) {
        if (value == null) {
            return null;
        }
        IOpenField foreignKeyField = null;
        if (dataModel != null) {
            foreignKeyField = findKeyField(paramName, type, db, dataModel);
        }
        if (foreignKeyField == null) {
            // Could not find foreign key field in foreign Data Table or current Test Table - fallback to index field
            foreignKeyField = type == null ? null : type.getIndexField();
        }

        return foreignKeyField;
    }

    /**
     * Finds the key field of a parameter by the first column that describes the parameter.
     */
    private static IOpenField findKeyField(String paramName, IOpenClass type, IDataBase db, ITableModel dataModel) {
        for (var colNum = 0; colNum < dataModel.getColumnCount(); colNum++) {
            var columnDescriptor = dataModel.getDescriptor(colNum);
            if (columnDescriptor != null) {
                var fieldChainTokens = columnDescriptor.getFieldChainTokens();
                if (fieldChainTokens.length > 0 && fieldChainTokens[0].getIdentifier().equals(paramName)) {
                    // Found first column descriptor for needed parameter
                    return getColumnKeyField(columnDescriptor, fieldChainTokens, type, db);
                }
            }
        }
        return null;
    }

    /**
     * Returns the foreign key field of a reference column, or the last field of the field chain of a column.
     */
    private static IOpenField getColumnKeyField(ColumnDescriptor columnDescriptor,
                                                IdentifierNode[] fieldChainTokens,
                                                IOpenClass type,
                                                IDataBase db) {
        if (columnDescriptor.isReference()
                && columnDescriptor instanceof ForeignKeyColumnDescriptor descriptor) {
            return descriptor.getForeignKeyField(type, db);
        }
        // Test data is described in the current Test Table
        if (fieldChainTokens.length > 1) {
            // The field of a complex bean
            var fieldName = fieldChainTokens[fieldChainTokens.length - 1];
            return type.getField(fieldName.getIdentifier());
        }
        return null;
    }

    /**
     * Checks if test description has only one error column with _error_ header.
     *
     * @return true or false
     */
    public boolean isEmptyOrNewStyleErrorDescription() {
        return errorFields.isEmpty()
                || (errorFields.size() == 1 && ThisField.THIS.equals(errorFields.getFirst().getName()));
    }
}
