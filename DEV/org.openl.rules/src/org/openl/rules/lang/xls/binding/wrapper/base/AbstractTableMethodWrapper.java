package org.openl.rules.lang.xls.binding.wrapper.base;

import java.util.Objects;

import lombok.experimental.Delegate;

import org.openl.rules.method.table.TableMethod;
import org.openl.types.IOpenMethod;
import org.openl.types.IOpenMethodHeader;

public abstract class AbstractTableMethodWrapper extends TableMethod {
    static {
        WrapperValidation.validateWrapperClass(AbstractTableMethodWrapper.class,
                AbstractTableMethodWrapper.class.getSuperclass());
    }

    @Delegate
    protected final TableMethod delegate;

    protected AbstractTableMethodWrapper(TableMethod delegate) {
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
        var that = (AbstractTableMethodWrapper) o;
        return delegate.equals(that.delegate);
    }

    @Override
    public int hashCode() {
        return delegate.hashCode();
    }
}
