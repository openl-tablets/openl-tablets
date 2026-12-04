package org.openl.rules.lang.xls.binding.wrapper.base;

import java.util.List;
import java.util.Objects;

import lombok.experimental.Delegate;

import org.openl.binding.impl.module.ModuleOpenClass;
import org.openl.rules.dt.DecisionTable;
import org.openl.types.IOpenMethod;
import org.openl.types.IOpenMethodHeader;

// The methods that only call super keep the state of the wrapper itself: Lombok forwards the others to the delegate.
@SuppressWarnings("java:S1185")
public abstract class AbstractDecisionTableWrapper extends DecisionTable {
    static {
        WrapperValidation.validateWrapperClass(AbstractDecisionTableWrapper.class,
                AbstractDecisionTableWrapper.class.getSuperclass());
    }

    @Delegate
    protected final DecisionTable delegate;

    protected AbstractDecisionTableWrapper(DecisionTable delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate cannot be null");
    }

    @Override
    public IOpenMethod getMethod() {
        return this;
    }

    @Override
    public String toString() {
        return delegate.toString();
    }

    @Override
    public int getDim() {
        return super.getDim();
    }

    @Override
    public IOpenMethodHeader getHeader() {
        return this;
    }

    @Override
    public void setDim(int dim) {
        super.setDim(dim);
    }

    @Override
    public List<DeferredChange> getDeferredChanges() {
        return super.getDeferredChanges();
    }

    @Override
    public void applyDeferredChanges() {
        super.applyDeferredChanges();
    }

    @Override
    public ModuleOpenClass getModule() {
        return super.getModule();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        var that = (AbstractDecisionTableWrapper) o;
        return delegate.equals(that.delegate);
    }

    @Override
    public int hashCode() {
        return delegate.hashCode();
    }
}
