package org.openl.rules.lang.xls.binding.wrapper;

import lombok.experimental.Delegate;

import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.binding.wrapper.base.AbstractTableMethodWrapper;
import org.openl.rules.method.table.TableMethod;
import org.openl.types.IOpenMethod;

// A wrapper is the table method it wraps, and the hierarchy of the engine methods is that deep already.
@SuppressWarnings("java:S110")
public final class TableMethodWrapper extends AbstractTableMethodWrapper implements IRulesMethodWrapper {

    @Delegate
    private final RulesMethodWrapperSupport support;

    public TableMethodWrapper(XlsModuleOpenClass xlsModuleOpenClass,
                              TableMethod delegate,
                              ContextPropertiesInjector contextPropertiesInjector,
                              boolean externalMethodCall) {
        super(delegate);
        this.support = new RulesMethodWrapperSupport(this,
                xlsModuleOpenClass,
                delegate,
                contextPropertiesInjector,
                externalMethodCall);
    }

    @Override
    public IOpenMethod getDelegate() {
        return delegate;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o)
            return true;
        if (o == null || getClass() != o.getClass())
            return false;
        var that = (TableMethodWrapper) o;
        return delegate.equals(that.delegate);
    }

    @Override
    public int hashCode() {
        return delegate.hashCode();
    }
}
