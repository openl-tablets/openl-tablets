package org.openl.rules.lang.xls.binding.wrapper.base;

import java.util.Map;
import java.util.Objects;

import lombok.experimental.Delegate;
import org.apache.commons.collections4.BidiMap;

import org.openl.rules.calc.Spreadsheet;
import org.openl.types.IOpenMethod;
import org.openl.types.IOpenMethodHeader;

// The methods that only call super keep the state of the wrapper itself: Lombok forwards the others to the delegate.
@SuppressWarnings("java:S1185")
public class AbstractSpreadsheetWrapper extends Spreadsheet {
    static {
        WrapperValidation.validateWrapperClass(AbstractSpreadsheetWrapper.class,
                AbstractSpreadsheetWrapper.class.getSuperclass());
    }

    @Delegate
    protected final Spreadsheet delegate;

    public AbstractSpreadsheetWrapper(Spreadsheet delegate) {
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
    public void setColumnDescriptions(Map<Integer, Integer> columnComments) {
        super.setColumnDescriptions(columnComments);
    }

    @Override
    public BidiMap<Integer, Integer> getRowDescriptions() {
        return super.getRowDescriptions();
    }

    @Override
    public void setRowDescriptions(Map<Integer, Integer> rowComments) {
        super.setRowDescriptions(rowComments);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        var that = (AbstractSpreadsheetWrapper) o;
        return delegate.equals(that.delegate);
    }

    @Override
    public int hashCode() {
        return delegate.hashCode();
    }
}
