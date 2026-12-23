package org.openl.rules.dt.algorithm.evaluator;

import java.lang.reflect.Array;

import org.openl.domain.IIntIterator;
import org.openl.rules.dt.element.ConditionCasts;
import org.openl.rules.dt.element.ICondition;
import org.openl.rules.dt.index.ARuleIndex;
import org.openl.rules.dt.index.EqualsIndex;
import org.openl.util.ArrayElements;

/**
 * @author snshor
 */
public class ContainsInArrayIndexedEvaluator extends AContainsInArrayIndexedEvaluator {

    public ContainsInArrayIndexedEvaluator(ConditionCasts conditionCasts) {
        super(conditionCasts);
    }

    @Override
    public ARuleIndex makeIndex(ICondition condition, IIntIterator iterator) {
        if (iterator.size() < 1) {
            return null;
        }

        var builder = new EqualsIndex.Builder();
        builder.setConditionCasts(conditionCasts);
        while (iterator.hasNext()) {
            var ruleN = iterator.nextInt();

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

    @Override
    public int getPriority() {
        return IConditionEvaluator.ARRAY_CONDITION_PRIORITY;
    }
}
