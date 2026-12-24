/*
 * Created on May 20, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.types.java;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Objects;

import lombok.Getter;
import org.jspecify.annotations.Nullable;

import org.openl.binding.MethodUtil;
import org.openl.exception.OpenLRuntimeException;
import org.openl.types.IMemberMetaInfo;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;
import org.openl.vm.IRuntimeEnv;

/**
 * @author snshor
 */
public class JavaOpenMethod implements IOpenMethod, IMethodSignature {
    private final Method method;
    // Made on the first call: most methods of a Java class are never called by rules. Its final fields make a racy
    // read safe, and a second invoker made by a race only repeats the warm-up.
    private @Nullable MethodInvoker invoker;
    @Getter
    private final IOpenClass[] parameterTypes;
    @Getter
    private final IOpenClass declaringClass;

    public JavaOpenMethod(Method method) {
        this.method = Objects.requireNonNull(method, "method cannot be null");
        this.parameterTypes = JavaOpenClass.getOpenClasses(method.getParameterTypes());
        this.declaringClass = JavaOpenClass.getOpenClass(method.getDeclaringClass());
    }

    @Override
    public String getDisplayName(int mode) {
        return MethodUtil.printSignature(this, mode);
    }

    @Override
    public @Nullable IMemberMetaInfo getInfo() {
        return null;
    }

    @Override
    public String getName() {
        return method.getName();
    }

    @Override
    public int getNumberOfParameters() {
        return getParameterTypes().length;
    }

    @Override
    public @Nullable String getParameterName(int i) {
        return null;
    }

    @Override
    public IOpenClass getParameterType(int i) {
        return getParameterTypes()[i];
    }

    @Override
    public IMethodSignature getSignature() {
        return this;
    }

    @Override
    public IOpenClass getType() {
        return JavaOpenClass.getOpenClass(method.getReturnType());
    }

    @Override
    public Object invoke(Object target, Object[] params, IRuntimeEnv env) {
        try {
            return invoker().invoke(target, params);
        } catch (Exception t) {
            throw failure(t);
        }
    }

    /**
     * Calls this static method of one or two parameters with the arguments themselves, as
     * {@link #invoke(Object, Object[], IRuntimeEnv)} does with an array of them, which is not made here.
     *
     * @param second the second argument, not used when the method takes one
     */
    public Object invokeStatic(@Nullable Object first, @Nullable Object second) {
        try {
            return invoker().invokeStatic(first, second);
        } catch (Exception t) {
            throw failure(t);
        }
    }

    /** Whether this method is a static one of two parameters. */
    public boolean isStaticOfTwo() {
        return isStatic() && method.getParameterCount() == 2;
    }

    /** Whether {@link #invokeStatic(Object, Object)} calls this method: a static one of one or two parameters. */
    public boolean isStaticOfOneOrTwo() {
        return isStatic() && (method.getParameterCount() == 1 || method.getParameterCount() == 2);
    }

    private MethodInvoker invoker() {
        var methodInvoker = invoker;
        if (methodInvoker == null) {
            methodInvoker = new MethodInvoker(method);
            invoker = methodInvoker;
        }
        return methodInvoker;
    }

    private OpenLRuntimeException failure(Exception e) {
        Throwable cause = e;
        if (e instanceof InvocationTargetException t) {
            cause = t.getTargetException();
            if (cause instanceof OpenLRuntimeException exception) {
                return exception;
            }
        }
        return new OpenLRuntimeException(getMessage(cause), cause);
    }

    private String getMessage(Throwable exception) {
        var message = exception.getMessage();
        if (message == null) {
            message = exception.toString();
        }
        return "Failure in the method '" + MethodUtil.printQualifiedMethodName(method) + "'. Cause: " + message;
    }

    @Override
    public boolean isStatic() {
        return Modifier.isStatic(method.getModifiers());
    }

    public Method getJavaMethod() {
        return method;
    }

    @Override
    public String toString() {
        return MethodUtil.printMethod(getName(), getParameterTypes());
    }
}
