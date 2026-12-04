package org.openl.rules.dt.data;

import org.openl.OpenL;
import org.openl.types.IOpenClass;
import org.openl.types.impl.AOpenField;
import org.openl.vm.IRuntimeEnv;

class DecisionExprField extends AOpenField {

    private final DecisionTableDataType decisionTableDataType;

    DecisionExprField(DecisionTableDataType decisionTableDataType, OpenL openl) {
        super(DecisionTableDataType.EXPR_FIELD_NAME, new DecisionExprFieldDataType(decisionTableDataType, openl));
        this.decisionTableDataType = decisionTableDataType;
    }

    @Override
    public Object get(Object target, IRuntimeEnv env) {
        return target;
    }

    @Override
    public IOpenClass getDeclaringClass() {
        return decisionTableDataType;
    }

}
