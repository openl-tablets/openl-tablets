package org.openl.rules.dt.data;

import org.openl.OpenL;
import org.openl.types.impl.AOpenField;
import org.openl.vm.IRuntimeEnv;

class ExprDecisionRowField extends AOpenField {

    ExprDecisionRowField(DecisionRowField decisionRowField, OpenL openl) {
        super(decisionRowField.getName(), new ExprDecisionRowFieldDataType(decisionRowField.getType(), openl));
    }

    @Override
    public Object get(Object target, IRuntimeEnv env) {
        return target;
    }

    @Override
    public String getDisplayName(int mode) {
        return null;
    }

}
