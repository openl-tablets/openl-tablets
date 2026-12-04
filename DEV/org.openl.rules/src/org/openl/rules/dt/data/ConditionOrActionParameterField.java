package org.openl.rules.dt.data;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import org.openl.rules.dt.IBaseDecisionRow;
import org.openl.types.IOpenClass;
import org.openl.types.impl.ADefaultOpenField;
import org.openl.vm.IRuntimeEnv;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class ConditionOrActionParameterField extends ADefaultOpenField {

    @Getter
    private final IBaseDecisionRow conditionOrAction;
    @Getter
    private final int paramNum;

    @Override
    public Object get(Object target, IRuntimeEnv env) {
        if (target == null) {
            return getType().nullObject();
        }
        return ((DecisionRowField.Values) target).get(paramNum);
    }

    @Override
    public boolean isConst() {
        return true;
    }

    @Override
    public IOpenClass getType() {
        return conditionOrAction.getParams()[paramNum].getType();
    }

    @Override
    public String getName() {
        return conditionOrAction.getParams()[paramNum].getName();
    }
}
