package org.openl.rules.lang.xls.binding.wrapper.base;

import java.util.Objects;

import lombok.experimental.Delegate;

import org.openl.rules.cmatch.ColumnMatch;
import org.openl.types.IOpenMethod;
import org.openl.types.IOpenMethodHeader;

public abstract class AbstractColumnMatchWrapper extends ColumnMatch {
    static {
        WrapperValidation.validateWrapperClass(AbstractColumnMatchWrapper.class,
                AbstractColumnMatchWrapper.class.getSuperclass());
    }

    @Delegate
    protected final ColumnMatch delegate;

    protected AbstractColumnMatchWrapper(ColumnMatch delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate cannot be null");
    }

    @Override
    public String toString() {
        return delegate.toString();
    }

    @Override
    public IOpenMethodHeader getHeader() {
        return this;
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
        var that = (AbstractColumnMatchWrapper) o;
        return delegate.equals(that.delegate);
    }

    @Override
    public int hashCode() {
        return delegate.hashCode();
    }
}
