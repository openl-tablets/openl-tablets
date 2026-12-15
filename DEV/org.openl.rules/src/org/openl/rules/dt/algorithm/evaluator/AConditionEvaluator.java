package org.openl.rules.dt.algorithm.evaluator;

import java.util.Objects;

import lombok.Getter;
import lombok.Setter;

import org.openl.domain.IDomain;
import org.openl.rules.dt.IBaseCondition;
import org.openl.rules.dt.element.ConditionCasts;
import org.openl.rules.dt.element.ICondition;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.types.impl.ParameterMethodCaller;

public abstract class AConditionEvaluator implements IConditionEvaluator {

    @Getter
    @Setter
    private String optimizedSourceCode;

    protected boolean indexExpressionUsed;

    protected final ConditionCasts conditionCasts;

    protected AConditionEvaluator(ConditionCasts conditionCasts) {
        this.conditionCasts = Objects.requireNonNull(conditionCasts, "conditionCasts cannot be null");
    }

    @Override
    public boolean isIndexed() {
        return true;
    }

    /**
     * Makes the evaluator serve a condition whose only parameter the optimizer has moved out of its expression.
     *
     * <p>The evaluator reports the given expression as its optimized source. Its formal source is the index
     * expression of the condition then.
     */
    public void useIndexExpression(String expression) {
        this.optimizedSourceCode = expression;
        this.indexExpressionUsed = true;
    }

    /**
     * The expression of a condition. An indexed evaluator is made only for a condition whose expression compiles, so
     * the condition always has one.
     */
    protected static IOpenSourceCodeModule conditionSource(IBaseCondition condition) {
        return Objects.requireNonNull(condition.getSourceCodeModule(), "The condition has no compiled expression");
    }

    protected static IOpenSourceCodeModule indexSourceCode(IBaseCondition condition) {
        return condition instanceof ICondition cond ? cond.getIndexSourceCodeModule() : condition.getSourceCodeModule();
    }

    @Override
    public IDomain<?> getRuleParameterDomain(IBaseCondition condition) throws DomainCanNotBeDefined {
        var mc = condition.getEvaluator();
        if (mc instanceof ParameterMethodCaller && !hasFormulas(condition)) {
            return indexedDomain(condition);
        }
        throw new DomainCanNotBeDefined("Not a Simple Expression", getFormalSourceCode(condition).getCode());
    }

    @Override
    public IDomain<?> getConditionParameterDomain(int paramIdx, IBaseCondition condition) throws DomainCanNotBeDefined {
        // a formula has no value until the rules run, so the values of the column are not known
        return hasFormulas(condition) ? null : indexedDomain(condition);
    }

    private static boolean hasFormulas(IBaseCondition condition) {
        return condition instanceof ICondition cond && cond.hasFormulas();
    }

    // Added to support dependent parameters

    // Each evaluator builds a domain of its own value type, such as integer ranges or any indexed values.
    @SuppressWarnings("java:S1452")
    protected abstract IDomain<?> indexedDomain(IBaseCondition condition) throws DomainCanNotBeDefined;

}
