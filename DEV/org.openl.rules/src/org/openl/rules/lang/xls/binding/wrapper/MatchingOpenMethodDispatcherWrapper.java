package org.openl.rules.lang.xls.binding.wrapper;

import lombok.experimental.Delegate;

import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.binding.wrapper.base.AbstractMatchingOpenMethodDispatcherWrapper;
import org.openl.rules.types.impl.MatchingOpenMethodDispatcher;
import org.openl.types.IOpenMethod;

public final class MatchingOpenMethodDispatcherWrapper extends AbstractMatchingOpenMethodDispatcherWrapper implements IRulesMethodWrapper {

    @Delegate
    private final RulesMethodWrapperSupport support;

    public MatchingOpenMethodDispatcherWrapper(XlsModuleOpenClass xlsModuleOpenClass,
                                               MatchingOpenMethodDispatcher delegate,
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
    public void addMethod(IOpenMethod candidate) {
        delegate.addMethod(candidate);
        support.refresh(delegate);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o)
            return true;
        if (o == null || getClass() != o.getClass())
            return false;
        var that = (MatchingOpenMethodDispatcherWrapper) o;
        return delegate.equals(that.delegate);
    }

    @Override
    public int hashCode() {
        return delegate.hashCode();
    }
}
