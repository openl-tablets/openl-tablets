package org.openl.binding.impl;


import lombok.Getter;
import lombok.experimental.Delegate;

import org.openl.binding.IBindingContext;
import org.openl.types.IOpenClass;

/**
 * @author snshor
 */
public class BindingContextDelegator implements IBindingContext {

    @Delegate(excludes = NotForwarded.class)
    @Getter
    protected final IBindingContext delegate;

    public BindingContextDelegator(IBindingContext delegate) {
        this.delegate = delegate;
    }

    @Override
    public IOpenClass findClosestClass(IOpenClass openClass1, IOpenClass openClass2) {
        var openClass = delegate.findClosestClass(openClass1, openClass2);
        return findOpenClass(openClass);
    }

    @Override
    public IOpenClass findParentClass(IOpenClass openClass1, IOpenClass openClass2) {
        var openClass = delegate.findParentClass(openClass1, openClass2);
        return findOpenClass(openClass);
    }

    protected IOpenClass findOpenClass(IOpenClass openClass) {
        return openClass;
    }

    /** The methods the delegate is not asked for. */
    private interface NotForwarded {
        String getTemporaryVarName();
    }
}
