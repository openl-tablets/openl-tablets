/*
 * Created on Jun 17, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.types.java;

import java.lang.reflect.Constructor;

import lombok.RequiredArgsConstructor;

import org.openl.binding.MethodUtil;
import org.openl.types.IMemberMetaInfo;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;
import org.openl.util.RuntimeExceptionWrapper;
import org.openl.vm.IRuntimeEnv;

/**
 * @author snshor
 */
@RequiredArgsConstructor
public class JavaOpenConstructor implements IOpenMethod, IMethodSignature {

    private final Constructor<?> constructor;

    private IOpenClass[] parameterTypes;

    @Override
    public IOpenClass getDeclaringClass() {
        return JavaOpenClass.getOpenClass(constructor.getDeclaringClass());
    }

    @Override
    public String getDisplayName(int mode) {
        return MethodUtil.printSignature(this, mode);
    }

    @Override
    public IMemberMetaInfo getInfo() {
        return null;
    }

    @Override
    public IOpenMethod getMethod() {
        return this;
    }

    @Override
    public String getName() {
        return "<init>";
    }

    @Override
    public int getNumberOfParameters() {
        return getParameterTypes().length;
    }

    @Override
    public String getParameterName(int i) {
        return "p" + i;
    }

    @Override
    public IOpenClass getParameterType(int i) {
        return getParameterTypes()[i];
    }

    @Override
    public synchronized IOpenClass[] getParameterTypes() {
        if (parameterTypes == null) {
            parameterTypes = JavaOpenClass.getOpenClasses(constructor.getParameterTypes());
        }

        return parameterTypes;
    }

    @Override
    public IMethodSignature getSignature() {
        return this;
    }

    @Override
    public IOpenClass getType() {
        return getDeclaringClass();
    }

    @Override
    public Object invoke(Object target, Object[] params, IRuntimeEnv env) {
        try {
            return constructor.newInstance(params);
        } catch (Exception t) {
            throw RuntimeExceptionWrapper.wrap(t);
        }
    }

    @Override
    public boolean isStatic() {
        return true;
    }

    @Override
    public boolean isConstructor() {
        return true;
    }

    @Override
    public String toString() {
        return getDeclaringClass().getName();
    }

    // The constructor belongs to a Java class that is known only at run time.
    @SuppressWarnings("java:S1452")
    public Constructor<?> getJavaConstructor() {
        return constructor;
    }
}
