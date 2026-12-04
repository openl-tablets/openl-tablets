package org.openl.rules.tbasic.runtime;

import lombok.Getter;
import lombok.experimental.Delegate;

import org.openl.types.impl.DelegatedDynamicObject;
import org.openl.vm.IRuntimeEnv;

/**
 * The <code>TBasicContextHolderEnv</code> contains full context for execution of Algorithm: runtime environment, VM,
 * variables and parameters to run with.
 */
public class TBasicContextHolderEnv implements IRuntimeEnv {
    @Delegate
    @Getter
    private final IRuntimeEnv env;
    @Getter
    private final TBasicVM tbasicVm;
    @Getter
    private final DelegatedDynamicObject tbasicTarget;
    @Getter
    private final Object[] tbasicParams;

    /**
     * Create an instance of <code>TBasicContextHolderEnv</code> initialized with environment,
     * <code>DelegatedDynamicObject</code> for variables,execution VM and parameters.
     */
    public TBasicContextHolderEnv(IRuntimeEnv env,
                                  DelegatedDynamicObject tbasicTarget,
                                  Object[] params,
                                  TBasicVM tbasicVM) {
        this.env = env;
        tbasicVm = tbasicVM;
        tbasicParams = params;
        this.tbasicTarget = tbasicTarget;
    }

    /**
     * Create new variable in context(if variable with specified name does not exist) and sets its value.
     *
     * @param variableName Name of variable to initiate.
     * @param value        Initial value of new variable.
     */
    public void assignValueToVariable(String variableName, Object value) {
        tbasicTarget.setFieldValue(variableName, value);
    }
}
