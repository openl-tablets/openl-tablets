package org.openl.rules.lang.xls.binding.wrapper;

import lombok.experimental.Delegate;

import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.binding.wrapper.base.AbstractAlgorithmSubroutineMethodWrapper;
import org.openl.rules.tbasic.AlgorithmSubroutineMethod;
import org.openl.types.IOpenMethod;

// A wrapper is the table method it wraps, and the hierarchy of the engine methods is that deep already.
// Wrappers are equal when they wrap the same method, as their base class says.
@SuppressWarnings({"java:S110", "java:S2160"})
public final class AlgorithmSubroutineMethodWrapper extends AbstractAlgorithmSubroutineMethodWrapper implements IRulesMethodWrapper {

    @Delegate
    private final RulesMethodWrapperSupport support;

    public AlgorithmSubroutineMethodWrapper(XlsModuleOpenClass xlsModuleOpenClass,
                                            AlgorithmSubroutineMethod delegate,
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
