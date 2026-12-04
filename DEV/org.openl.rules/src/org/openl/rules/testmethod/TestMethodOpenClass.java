package org.openl.rules.testmethod;

import lombok.Getter;

import org.openl.rules.context.ContextAttributes;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.types.IOpenMethod;
import org.openl.types.impl.ADynamicClass;
import org.openl.types.impl.DynamicObject;
import org.openl.types.impl.DynamicObjectField;
import org.openl.types.java.JavaOpenClass;
import org.openl.vm.IRuntimeEnv;

// OpenL types are equal by their instance class, which binding and casts rely on; the state added here is not identity.
@SuppressWarnings("java:S2160")
public class TestMethodOpenClass extends ADynamicClass {

    /** The field of a test case that holds its ID, the {@code _id_} column of a test table. */
    static final String ROW_ID = "_id_";

    /** The business properties of the project: they give the attributes of the context of a test case. */
    private final PropertyModel propertyModel;

    public TestMethodOpenClass(String tableName, IOpenMethod testedMethod, PropertyModel propertyModel) {

        super(tableName + "TestClass", DynamicObject.class);
        this.propertyModel = propertyModel;

        init(testedMethod);
    }

    @Override
    public Object newInstance(IRuntimeEnv env) {
        return new DynamicObject(this);
    }

    @Getter
    private IOpenMethod testedMethod;

    protected void init(IOpenMethod testedMethod) {

        this.testedMethod = testedMethod;

        addParameterFields(testedMethod);

        addExpectedResult(testedMethod);

        addDescription();

        addContext();

        addExpectedError();

        addTestId();
    }

    protected void addParameterFields(IOpenMethod testedMethod) {
        var parameterTypes = testedMethod.getSignature().getParameterTypes();

        for (var i = 0; i < parameterTypes.length; i++) {
            var name = testedMethod.getSignature().getParameterName(i);
            var parameterField = new DynamicObjectField(this, name, parameterTypes[i]);

            addField(parameterField);
        }
    }

    protected void addExpectedError() {
        var errorField = new DynamicObjectField(this,
                TestMethodHelper.EXPECTED_ERROR,
                new UserErrorOpenClass());
        addField(errorField);
    }

    protected void addContext() {
        var contextField = new DynamicObjectField(this,
                TestMethodHelper.CONTEXT_NAME,
                ContextAttributes.openClass(propertyModel));
        addField(contextField);
    }

    protected void addDescription() {
        var descriptionField = new DynamicObjectField(this,
                TestMethodHelper.DESCRIPTION_NAME,
                JavaOpenClass.STRING);
        addField(descriptionField);
    }

    protected void addExpectedResult(IOpenMethod testedMethod) {
        var resultField = new DynamicObjectField(this,
                TestMethodHelper.EXPECTED_RESULT_NAME,
                testedMethod.getType());
        addField(resultField);
    }

    protected void addTestId() {
        var idField = new DynamicObjectField(this, ROW_ID, JavaOpenClass.STRING);
        addField(idField);
    }
}
