package org.openl.rules.dt.data;

import org.openl.OpenL;
import org.openl.types.impl.AOpenField;
import org.openl.vm.IRuntimeEnv;

class DecisionExprField extends AOpenField {

    DecisionExprField(DecisionTableDataType decisionTableDataType, OpenL openl) {
        super(DecisionTableDataType.EXPR_FIELD_NAME,
                new DecisionExprFieldDataType(decisionTableDataType, openl),
                decisionTableDataType);
    }

    @Override
    public Object get(Object target, IRuntimeEnv env) {
        return target;
    }

}
