package org.openl.rules.dt.element;

import org.openl.OpenL;
import org.openl.binding.IBindingContext;
import org.openl.binding.impl.AsWrittenBindingContext;
import org.openl.rules.dt.DecisionTable;
import org.openl.rules.dt.Expr;
import org.openl.rules.dt.IBaseDecisionRow;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.table.ILogicalTable;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.vm.IRuntimeEnv;

/**
 * @author snshor
 */
public interface IDecisionRow extends IBaseDecisionRow {

    boolean hasFormulas();

    Expr getExpr();

    void clearParamValues();

    void clearExprs();

    /** Binds the formulas of the cells once more, as they are written, for the code that reads them by $Expr. */
    void bindExprsAsWritten(OpenL openl, AsWrittenBindingContext asWritten);

    /** Binds the expression of the row once more, as it is written, for the code that reads it by $Expr. */
    void bindExprAsWritten(OpenL openl, AsWrittenBindingContext asWritten);

    /** Lets go of the expression of the row, which no expression of the table reads. */
    void clearExpr();

    boolean isCondition();

    ILogicalTable getInfoTable();

    void prepareParams(OpenL openl, IBindingContext bindingContext);

    // Every row type prepares with the table, its header, the rule row and the binding state.
    @SuppressWarnings("java:S107")
    void prepare(DecisionTable decisionTable,
                 IOpenClass methodType,
                 IMethodSignature signature,
                 OpenL openl,
                 IBindingContext bindingContext,
                 IOpenClass ruleExecutionType,
                 TableSyntaxNode tableSyntaxNode) throws SyntaxNodeException;

    void loadValues(Object[] dest, int offset, int ruleN, Object target, Object[] tableParams, IRuntimeEnv env);

    Object loadValue(int row, int ruleN, Object target, Object[] tableParams, IRuntimeEnv env);

}
