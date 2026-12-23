package org.openl.rules.dt.algorithm.evaluator;

import java.lang.reflect.Array;

import org.openl.domain.IIntIterator;
import org.openl.rules.dt.element.ConditionCasts;
import org.openl.rules.dt.element.ICondition;
import org.openl.rules.dt.index.EqualsIndexV2;
import org.openl.rules.dt.index.IRuleIndex;
import org.openl.util.ArrayElements;

public class ContainsInArrayIndexedEvaluatorV2 extends AContainsInArrayIndexedEvaluator {

    public ContainsInArrayIndexedEvaluatorV2(ConditionCasts conditionCasts) {
        super(conditionCasts);
    }

    @Override
    public IRuleIndex makeIndex(ICondition condition, IIntIterator iterator) {
        if (iterator.size() < 1) {
            return null;
        }

        var builder = new EqualsIndexV2.Builder();
        builder.setConditionCasts(conditionCasts);
        while (iterator.hasNext()) {
            var ruleN = iterator.nextInt();
            builder.addRule(ruleN);

            if (condition.hasNoValue(ruleN)) {
                builder.putEmptyRule(ruleN);
                continue;
            }

            var values = condition.getParamValue(0, ruleN);

            var length = Array.getLength(values);

            for (var j = 0; j < length; j++) {
                Object value = ArrayElements.get(values, j);
                value = conditionCasts.castToInputType(value);
                builder.putValueToRule(value, ruleN);
            }
        }
        return builder.build();
    }

    public ContainsInArrayIndexedEvaluator toV1() {
        var evaluator = new ContainsInArrayIndexedEvaluator(conditionCasts);
        evaluator.setOptimizedSourceCode(getOptimizedSourceCode());
        return evaluator;
    }

    @Override
    public int getPriority() {
        return IConditionEvaluator.ARRAY_CONDITION_PRIORITY_V2;
    }

}
