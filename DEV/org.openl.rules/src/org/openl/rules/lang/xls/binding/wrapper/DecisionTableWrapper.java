package org.openl.rules.lang.xls.binding.wrapper;

import lombok.Getter;
import lombok.experimental.Delegate;

import org.openl.rules.calc.CustomSpreadsheetResultOpenClass;
import org.openl.rules.dt.DecisionTable;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.binding.wrapper.base.AbstractDecisionTableWrapper;
import org.openl.types.IOpenMethod;

// A wrapper is the table method it wraps, and the hierarchy of the engine methods is that deep already.
@SuppressWarnings("java:S110")
public final class DecisionTableWrapper extends AbstractDecisionTableWrapper implements IRulesMethodWrapper {

    @Delegate
    private final RulesMethodWrapperSupport support;
    @Getter
    private final CustomSpreadsheetResultOpenClass customSpreadsheetResultType;

    public DecisionTableWrapper(XlsModuleOpenClass xlsModuleOpenClass,
                                DecisionTable delegate,
                                ContextPropertiesInjector contextPropertiesInjector,
                                boolean externalMethodCall) {
        super(delegate);
        this.support = new RulesMethodWrapperSupport(this,
                xlsModuleOpenClass,
                delegate,
                contextPropertiesInjector,
                externalMethodCall);
        this.customSpreadsheetResultType = (CustomSpreadsheetResultOpenClass) WrapperLogic
                .toModuleType(delegate.getCustomSpreadsheetResultType(), xlsModuleOpenClass);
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
        var that = (DecisionTableWrapper) o;
        return delegate.equals(that.delegate);
    }

    @Override
    public int hashCode() {
        return delegate.hashCode();
    }
}
