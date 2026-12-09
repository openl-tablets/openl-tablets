package org.openl.rules.testmethod;

import lombok.Getter;
import org.jspecify.annotations.Nullable;

import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.NullOpenClass;
import org.openl.types.impl.ParameterDeclaration;
import org.openl.types.java.JavaOpenClass;

// A parameter is equal by name and type; its test value stays out.
@SuppressWarnings("java:S2160")
public class ParameterWithValueDeclaration extends ParameterDeclaration {
    public static final ParameterWithValueDeclaration[] EMPTY_ARRAY = new ParameterWithValueDeclaration[0];
    @Getter
    private final Object value;

    /**
     * The key field for the value. For example firstName for a Driver. Can be first field for an object. For now the
     * field is used instead of calculated field value. It's needed to handle arrays of objects: for an array of Driver
     * key field (foreign key) will be firstName, not array index. So array of Driver can be displayed as array of first
     * names instead of array of big Driver objects. Can be refactored later if such cases will be handled correctly.
     */
    @Getter
    private final @Nullable IOpenField keyField;

    public ParameterWithValueDeclaration(String paramName,
                                         Object value,
                                         IOpenClass parameterType,
                                         @Nullable IOpenField keyField) {
        super(parameterType, paramName);
        this.value = value;
        this.keyField = keyField;
    }

    public ParameterWithValueDeclaration(String paramName, Object value, IOpenClass parameterType) {
        this(paramName, value, parameterType, null);
    }

    public ParameterWithValueDeclaration(String paramName, Object value) {
        this(paramName, value, getParamType(value), null);
    }

    public static IOpenClass getParamType(Object value) {
        if (value == null) {
            return NullOpenClass.the;
        }
        return JavaOpenClass.getOpenClass(value.getClass());
    }
}
