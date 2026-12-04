package org.openl.rules.lang.xls.binding.wrapper;

import java.util.Objects;

import lombok.Getter;

import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;
import org.openl.vm.IRuntimeEnv;

/**
 * The state and the behaviour that every wrapper of a rules method has on top of the method it wraps.
 *
 * <p>A wrapper belongs to a module. It shows the result type and the signature of the wrapped method in the types
 * of that module, and invokes the method with the context properties taken from the arguments.
 *
 * <p>The wrappers extend the classes of the methods they wrap, so they cannot share a base class. Each wrapper
 * forwards its public methods of the same names to this object instead.
 *
 * @author Yury Molchan
 */
final class RulesMethodWrapperSupport {

    private final IRulesMethodWrapper wrapper;
    @Getter
    private final XlsModuleOpenClass xlsModuleOpenClass;
    @Getter
    private final ContextPropertiesInjector contextPropertiesInjector;
    @Getter
    private IOpenClass type;
    @Getter
    private IMethodSignature signature;
    private final TopClassOpenMethodWrapperCache topClassOpenMethodWrapperCache;
    private final boolean externalMethodCall;

    RulesMethodWrapperSupport(IRulesMethodWrapper wrapper,
                              XlsModuleOpenClass xlsModuleOpenClass,
                              IOpenMethod delegate,
                              ContextPropertiesInjector contextPropertiesInjector,
                              boolean externalMethodCall) {
        this.wrapper = wrapper;
        this.xlsModuleOpenClass = Objects.requireNonNull(xlsModuleOpenClass, "xlsModuleOpenClass cannot be null");
        this.contextPropertiesInjector = contextPropertiesInjector;
        this.topClassOpenMethodWrapperCache = new TopClassOpenMethodWrapperCache(wrapper);
        this.externalMethodCall = externalMethodCall;
        refresh(delegate);
    }

    /**
     * Rebuilds the result type and the signature after the wrapped method has changed.
     */
    void refresh(IOpenMethod delegate) {
        this.type = WrapperLogic.buildMethodReturnType(delegate, xlsModuleOpenClass);
        this.signature = WrapperLogic.buildMethodSignature(delegate, xlsModuleOpenClass);
    }

    public Object invoke(Object target, Object[] params, IRuntimeEnv env) {
        return WrapperLogic.invoke(wrapper, target, params, env, externalMethodCall);
    }

    public IOpenMethod getTopOpenClassMethod(IOpenClass openClass) {
        return topClassOpenMethodWrapperCache.getTopOpenClassMethod(openClass);
    }
}
