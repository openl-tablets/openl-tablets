package org.openl.rules.dt.data;

import org.apache.commons.lang3.StringUtils;

import org.openl.rules.calc.SpreadsheetStructureBuilder;
import org.openl.rules.dt.element.RuleRow;
import org.openl.types.IOpenClass;
import org.openl.types.impl.AOpenField;
import org.openl.types.java.JavaOpenClass;
import org.openl.vm.IRuntimeEnv;

public class DecisionRuleNameField extends AOpenField {

    private final DecisionTableDataType decisionTableDataType;
    private final RuleRow ruleRow;

    DecisionRuleNameField(DecisionTableDataType decisionTableDataType, RuleRow ruleRow) {
        super(SpreadsheetStructureBuilder.DOLLAR_SIGN + "Rule", JavaOpenClass.STRING);
        this.decisionTableDataType = decisionTableDataType;
        this.ruleRow = ruleRow;
    }

    @Override
    public Object get(Object target, IRuntimeEnv env) {
        var reo = (RuleExecutionObject) target;
        var rowNum = reo.getRuleNum();
        return ruleRow != null ? ruleRow.getRuleName(rowNum) : StringUtils.EMPTY;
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
