package org.openl.binding.impl.method;

import java.util.Objects;

import lombok.Getter;

import org.openl.binding.MethodUtil;
import org.openl.types.IMemberMetaInfo;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;
import org.openl.vm.IRuntimeEnv;

public abstract class AOpenMethodDelegator implements IOpenMethod, IMethodSignature {
    @Getter
    private final IOpenMethod delegate;

    protected AOpenMethodDelegator(IOpenMethod delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate cannot be null");
    }

    /** The method behind every delegator that wraps it, or the given method when no delegator wraps it. */
    public static IOpenMethod unwrap(IOpenMethod method) {
        var unwrapped = method;
        while (unwrapped instanceof AOpenMethodDelegator delegator) {
            unwrapped = delegator.getDelegate();
        }
        return unwrapped;
    }

    @Override
    public IOpenClass getType() {
        return getDelegate().getType();
    }

    @Override
    public IOpenClass getDeclaringClass() {
        return getDelegate().getDeclaringClass();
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
    public String getName() {
        return getDelegate().getName();
    }

    @Override
    public int getNumberOfParameters() {
        return getDelegate().getSignature().getNumberOfParameters();
    }

    @Override
    public String getParameterName(int i) {
        return getDelegate().getSignature().getParameterName(i);
    }

    @Override
    public IOpenClass getParameterType(int i) {
        return getDelegate().getSignature().getParameterType(i);
    }

    @Override
    public IOpenClass[] getParameterTypes() {
        return getDelegate().getSignature().getParameterTypes();
    }

    @Override
    public IMethodSignature getSignature() {
        return this;
    }

    @Override
    public boolean isStatic() {
        return getDelegate().isStatic();
    }

    @Override
    public boolean isConstructor() {
        return getDelegate().isConstructor();
    }

    @Override
    public String toString() {
        return getName();
    }

    @Override
    public Object invoke(Object target, Object[] params, IRuntimeEnv env) {
        return delegate.invoke(target, params, env);
    }
}
