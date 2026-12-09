package org.openl.rules.dt.algorithm.evaluator;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import org.openl.domain.IIntSelector;
import org.openl.rules.dt.element.ICondition;
import org.openl.rules.dt.type.BooleanTypeAdaptor;
import org.openl.util.ArrayTool;
import org.openl.vm.IRuntimeEnv;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class ContainsInOrNotInArraySelector implements IIntSelector {

    private final ICondition condition;
    private final Object value;
    private final Object target;
    private final Object[] params;
    private final BooleanTypeAdaptor adaptor;
    private final IRuntimeEnv env;

    @Override
    public boolean select(int ruleN) {

        if (condition.isEmpty(ruleN)) {
            return true;
        }

        Object[] realParams = new Object[condition.getNumberOfParams()];

        condition.loadValues(realParams, 0, ruleN, target, this.params, env);

        if (realParams.length < 2 || realParams[1] == null) {
            return true;
        }

        var isIn = realParams[0] == null || adaptor.extractBooleanValue(realParams[0]);

        return ArrayTool.contains(realParams[1], value) ^ isIn;
    }
}
