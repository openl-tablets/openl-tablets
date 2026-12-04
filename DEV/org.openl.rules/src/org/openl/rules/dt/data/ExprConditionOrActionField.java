package org.openl.rules.dt.data;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import org.openl.rules.dt.Expr;
import org.openl.types.IOpenClass;
import org.openl.types.impl.ADefaultOpenField;
import org.openl.vm.IRuntimeEnv;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
class ExprConditionOrActionField extends ADefaultOpenField {
    private final DecisionRowField decisionRowField;

    @Override
    public Object get(Object target, IRuntimeEnv env) {
        return decisionRowField.getConditionOrAction().getExpr();
    }

    @Override
    public String getName() {
        return decisionRowField.getConditionOrAction().getName();
    }

    @Override
    public IOpenClass getType() {
        return Expr.EXPR_JAVA_OPEN_CLASS;
    }
}
