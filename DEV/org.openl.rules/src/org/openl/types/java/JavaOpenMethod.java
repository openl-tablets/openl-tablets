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
    public IOpenMethod getMethod() {
        return this;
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
            var methodInvoker = invoker;
            if (methodInvoker == null) {
                methodInvoker = new MethodInvoker(method);
                invoker = methodInvoker;
            }
            return methodInvoker.invoke(target, params);
        } catch (InvocationTargetException t) {
            var targetException = t.getTargetException();
            if (targetException instanceof OpenLRuntimeException exception) {
                throw exception;
            }
            var msg = getMessage(targetException);
            throw new OpenLRuntimeException(msg, targetException);
        } catch (Exception t) {
            var msg = getMessage(t);
            throw new OpenLRuntimeException(msg, t);
        }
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

    @Override
    public boolean isConstructor() {
        return false;
    }
}
