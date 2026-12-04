package org.openl.rules.lang.xls.types;

import java.util.Objects;

import lombok.Getter;
import lombok.experimental.Delegate;

import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;
import org.openl.types.IParameterDeclaration;
import org.openl.types.java.JavaOpenConstructor;

public class DatatypeOpenConstructor extends JavaOpenConstructor {

    private static final IParameterDeclaration[] EMPTY = IParameterDeclaration.EMPTY;

    @Delegate(excludes = NotForwarded.class)
    private final JavaOpenConstructor delegator;
    @Getter
    private final IOpenClass declaringClass;
    private final IParameterDeclaration[] parameters;

    public DatatypeOpenConstructor(JavaOpenConstructor delegator, IOpenClass declaringClass) {
        this(delegator, declaringClass, EMPTY);
    }

    public DatatypeOpenConstructor(JavaOpenConstructor delegator,
                                   IOpenClass declaringClass,
                                   IParameterDeclaration[] parameters) {
        super(delegator.getJavaConstructor());
        this.delegator = delegator;
        this.declaringClass = declaringClass;
        this.parameters = Objects.requireNonNull(parameters);
    }

    @Override
    public int getNumberOfParameters() {
        return parameters.length;
    }

    @Override
    public String getParameterName(int i) {
        return parameters[i].getName();
    }

    @Override
    public IOpenClass getParameterType(int i) {
        return parameters[i].getType();
    }

    @Override
    public synchronized IOpenClass[] getParameterTypes() {
        if (parameters.length == 0) {
            return IOpenClass.EMPTY;
        }
        IOpenClass[] parameterTypes = new IOpenClass[parameters.length];
        for (var i = 0; i < parameters.length; i++) {
            parameterTypes[i] = parameters[i].getType();
        }
        return parameterTypes;
    }

    @Override
    public IOpenClass getType() {
        return declaringClass;
    }

    @Override
    public String toString() {
        return getDeclaringClass().getName();
    }

    /** The methods the delegate is not asked for. */
    private interface NotForwarded {
        IOpenMethod getMethod();

        IMethodSignature getSignature();
    }
}
