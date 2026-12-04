package org.openl.rules.lang.xls.binding.wrapper.base;

import java.util.Objects;

import lombok.experimental.Delegate;

import org.openl.rules.types.impl.MatchingOpenMethodDispatcher;
import org.openl.types.IOpenMethod;

public abstract class AbstractMatchingOpenMethodDispatcherWrapper extends MatchingOpenMethodDispatcher {
    static {
        WrapperValidation.validateWrapperClass(AbstractMatchingOpenMethodDispatcherWrapper.class,
                AbstractMatchingOpenMethodDispatcherWrapper.class.getSuperclass());
    }

    @Delegate
    protected final MatchingOpenMethodDispatcher delegate;

    protected AbstractMatchingOpenMethodDispatcherWrapper(MatchingOpenMethodDispatcher delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate cannot be null");
    }

    @Override
    public IOpenMethod getMethod() {
        return this;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        var that = (AbstractMatchingOpenMethodDispatcherWrapper) o;
        return delegate.equals(that.delegate);
    }

    @Override
    public int hashCode() {
        return delegate.hashCode();
    }
}
