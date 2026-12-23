package org.openl.rules.dt;

import org.openl.rules.table.ILogicalTable;
import org.openl.source.ITextSourceCodeModule;
import org.openl.types.IOpenMethod;
import org.openl.types.IParameterDeclaration;

/**
 * @author snshor
 */
public interface IBaseDecisionRow {

    String getName();

    int getNumberOfParams();

    IParameterDeclaration[] getParams();

    int getNumberOfRules();

    boolean isEmpty(int ruleN);

    boolean hasFormula(int ruleN);

    /**
     * Whether the rule gives no value to an index: its cells are blank, or one of them is a formula.
     */
    default boolean hasNoValue(int ruleN) {
        return isEmpty(ruleN) || hasFormula(ruleN);
    }

    Object getParamValue(int paramIdx, int ruleN);

    Expr getExprValue(int paramIdx, int ruleN);

    ILogicalTable getValueCell(int column);

    IOpenMethod getMethod();

    /**
     * @return Parsed table that contains this decision row.
     */
    ILogicalTable getDecisionTable();

    ITextSourceCodeModule getSourceCodeModule();

    void removeDebugInformation();

}
