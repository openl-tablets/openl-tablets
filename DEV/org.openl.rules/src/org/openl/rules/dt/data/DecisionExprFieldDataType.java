package org.openl.rules.dt.data;

import lombok.Getter;

import org.openl.OpenL;
import org.openl.binding.exception.AmbiguousFieldException;
import org.openl.binding.impl.component.ComponentOpenClass;
import org.openl.rules.calc.SpreadsheetStructureBuilder;
import org.openl.rules.dt.DTColumnsDefinitionField;
import org.openl.types.IOpenField;

// OpenL types are equal by their instance class, which binding and casts rely on; the state added here is not identity.
@SuppressWarnings("java:S2160")
public class DecisionExprFieldDataType extends ComponentOpenClass {
    private final DecisionTableDataType decisionTableDataType;

    @Getter
    private boolean exprParameterFieldIsUsed;

    /** An expression of the table reads the expression of a condition or an action, such as {@code $Expr.C1}. */
    @Getter
    private boolean exprFieldIsUsed;

    DecisionExprFieldDataType(DecisionTableDataType decisionTableDataType, OpenL openl) {
        super(DecisionExprFieldDataType.class.getSimpleName(), openl);
        this.decisionTableDataType = decisionTableDataType;
    }

    @Override
    public IOpenField getField(String name, boolean strictMatch) throws AmbiguousFieldException {
        var openField = decisionTableDataType.getField(name, strictMatch);
        if (openField instanceof DecisionRowField decisionRowField) {
            exprParameterFieldIsUsed = true;
            return new ExprDecisionRowField(decisionRowField, getOpenl());
        } else if (openField instanceof ConditionOrActionDirectParameterField field2) {
            exprParameterFieldIsUsed = true;
            return new ExprParameterField(field2);
        } else if (openField instanceof DTColumnsDefinitionField field1) {
            return new ExprParameterDTColumnsDefinitionField(field1);
        } else if (openField == null && name != null && !name.startsWith(SpreadsheetStructureBuilder.DOLLAR_SIGN)) {
            openField = decisionTableDataType.getField(SpreadsheetStructureBuilder.DOLLAR_SIGN + name, strictMatch);
            if (openField instanceof DecisionRowField field) {
                exprFieldIsUsed = true;
                return new ExprConditionOrActionField(field);
            }
        }
        return null;
    }
}
