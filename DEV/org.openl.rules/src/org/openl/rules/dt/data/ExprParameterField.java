package org.openl.rules.dt.data;

import org.openl.rules.dt.Expr;
import org.openl.rules.dt.IBaseDecisionRow;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.impl.ADefaultOpenField;
import org.openl.vm.IRuntimeEnv;

class ExprParameterField extends ADefaultOpenField {
    private final IBaseDecisionRow conditionOrAction;
    private final int paramNum;
    private final IOpenField delegate;

    ExprParameterField(ConditionOrActionDirectParameterField conditionOrActionDirectParameterField) {
        this.conditionOrAction = conditionOrActionDirectParameterField.getConditionOrAction();
        this.paramNum = conditionOrActionDirectParameterField.getParamNum();
        this.delegate = conditionOrActionDirectParameterField;
    }

    ExprParameterField(ConditionOrActionParameterField conditionOrActionParameterField) {
        this.conditionOrAction = conditionOrActionParameterField.getConditionOrAction();
        this.paramNum = conditionOrActionParameterField.getParamNum();
        this.delegate = conditionOrActionParameterField;
    }

    @Override
    public Object get(Object target, IRuntimeEnv env) {
        var reo = (RuleExecutionObject) target;
        var ruleNum = reo.getRuleNum();
        var expr = conditionOrAction.getExprValue(paramNum, ruleNum);
        return expr != null ? expr : Expr.NULL_EXPR;
    }

    @Override
    public String getDisplayName(int mode) {
        return delegate.getDisplayName(mode);
    }

    @Override
    public String getName() {
        return delegate.getName();
    }

    @Override
    public IOpenClass getType() {
        return Expr.EXPR_JAVA_OPEN_CLASS;
    }
}
