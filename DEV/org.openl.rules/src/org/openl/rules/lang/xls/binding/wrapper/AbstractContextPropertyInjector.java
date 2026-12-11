package org.openl.rules.lang.xls.binding.wrapper;

import java.util.Objects;

import org.openl.exception.OpenlNotCheckedException;
import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.vm.IRuntimeEnv;
import org.openl.vm.SimpleRuntimeEnv;

/**
 * Puts a value an argument of a call gives into the runtime context of the call.
 *
 * <p>The first value that differs from the one of the current context makes a copy of the context; the next values
 * go into that copy. A value the current context already has makes no copy, so the call runs in the current context.
 */
abstract class AbstractContextPropertyInjector {

    // Telling an undefined request value from null is a product decision about the runtime context.
    @SuppressWarnings("java:S1135")
    public IRulesRuntimeContext inject(Object[] params,
                                       IRuntimeEnv env,
                                       SimpleRuntimeEnv simpleRuntimeEnv,
                                       IRulesRuntimeContext rulesRuntimeContext) {
        if (isProcessable(params)) {
            var value = getValue(params, env);
            if (value == null && "locale".equals(getContextProperty())) {
                // Do not reset locale to null, because of default locale should always present.
                // See: org.openl.rules.context.RulesRuntimeContextFactory
                // TODO: Find more common solution, where if the value in the request is not defined, then it should not be
                //       reset to null, like 'undefined' in JavaScript.
                return rulesRuntimeContext;
            }
            if (rulesRuntimeContext == null) {
                var currentRuntimeContext = (IRulesRuntimeContext) simpleRuntimeEnv.getContext();
                if (Objects.equals(currentRuntimeContext.getValue(getContextProperty()), value)) {
                    // The context already has the value: the call goes on in it, with the methods it has chosen
                    return null;
                }
                try {
                    rulesRuntimeContext = currentRuntimeContext.clone();
                    rulesRuntimeContext.setValue(getContextProperty(), value);
                } catch (CloneNotSupportedException e) {
                    throw new OpenlNotCheckedException(e);
                }
            } else {
                rulesRuntimeContext.setValue(getContextProperty(), value);
            }
        }
        return rulesRuntimeContext;
    }

    protected abstract Object getValue(Object[] params, IRuntimeEnv env);

    protected abstract boolean isProcessable(Object[] params);

    protected abstract String getContextProperty();

}
