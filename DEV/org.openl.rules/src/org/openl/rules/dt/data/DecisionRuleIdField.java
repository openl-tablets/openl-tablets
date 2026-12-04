package org.openl.rules.dt.data;

import org.openl.rules.calc.SpreadsheetStructureBuilder;
import org.openl.types.IOpenClass;
import org.openl.types.impl.AOpenField;
import org.openl.types.java.JavaOpenClass;
import org.openl.vm.IRuntimeEnv;

public class DecisionRuleIdField extends AOpenField {

    private final DecisionTableDataType decisionTableDataType;

    DecisionRuleIdField(DecisionTableDataType decisionTableDataType) {
        super(SpreadsheetStructureBuilder.DOLLAR_SIGN + "RuleId", JavaOpenClass.getOpenClass(Integer.class));
        this.decisionTableDataType = decisionTableDataType;
    }

    @Override
    public Object get(Object target, IRuntimeEnv env) {
        var reo = (RuleExecutionObject) target;
        return reo.getRuleNum() + 1;
    }

    @Override
    public boolean isConst() {
        return true;
    }

    @Override
    public IOpenClass getDeclaringClass() {
        return decisionTableDataType;
    }

}
