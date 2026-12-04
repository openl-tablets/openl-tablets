package org.openl.rules.lang.xls.binding.wrapper;

import lombok.experimental.Delegate;

import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.binding.wrapper.base.AbstractTableMethodWrapper;
import org.openl.rules.method.table.TableMethod;
import org.openl.types.IOpenMethod;

// A wrapper is the table method it wraps, and the hierarchy of the engine methods is that deep already.
// Wrappers are equal when they wrap the same method, as their base class says.
@SuppressWarnings({"java:S110", "java:S2160"})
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
}
