package org.openl.rules.dt.algorithm.evaluator;

import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

import org.openl.domain.EnumDomain;
import org.openl.domain.IDomain;
import org.openl.domain.IIntIterator;
import org.openl.domain.IIntSelector;
import org.openl.rules.dt.IBaseCondition;
import org.openl.rules.dt.element.ConditionCasts;
import org.openl.rules.dt.element.ICondition;
import org.openl.rules.helpers.NumberUtils;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.vm.IRuntimeEnv;

public abstract class AContainsInArrayIndexedEvaluator extends AConditionEvaluator {

    private int uniqueKeysSize = -1;
    private int maxArrayLength = -1;

    protected AContainsInArrayIndexedEvaluator(ConditionCasts conditionCasts) {
        super(conditionCasts);
    }

    @Override
    public IOpenSourceCodeModule getFormalSourceCode(IBaseCondition condition) {
        if (indexExpressionUsed) {
            return indexSourceCode(condition);
        }
        var cparams = condition.getParams();

        var conditionSource = condition.getSourceCodeModule();

        var code = "containsCtr(%1$s, %2$s)".formatted(cparams[0].getName(), conditionSource.getCode());

        return new StringSourceCodeModule(code, conditionSource.getUri());
    }

    @Override
    public IIntSelector getSelector(ICondition condition, Object target, Object[] params, IRuntimeEnv env) {
        var value = condition.getEvaluator().invoke(target, params, env);
        // an empty value matches no rule, as in the index, rather than the value a cast makes of it
        return new ContainsInArraySelector(condition,
                value == null ? null : conditionCasts.castToConditionType(value),
                target,
                params,
                env);
    }

    @Override
    public boolean isIndexed() {
        return true;
    }

    @Override
    public int countUniqueKeys(ICondition condition, IIntIterator it) {
        if (uniqueKeysSize < 0) {
            countUniqueKeysAndMaxArrayLength(condition, it);
        }
        return uniqueKeysSize;
    }

    public int getMaxArrayLength(ICondition condition, IIntIterator it) {
        if (maxArrayLength < 0) {
            countUniqueKeysAndMaxArrayLength(condition, it);
        }
        return maxArrayLength;
    }

    private void countUniqueKeysAndMaxArrayLength(ICondition condition, IIntIterator it) {
        Set<Object> uniqueVals = null;
        while (it.hasNext()) {
            var i = it.nextInt();
            if (condition.isEmpty(i)) {
                continue;
            }
            var values = condition.getParamValue(0, i);
            var length = Array.getLength(values);
            maxArrayLength = Math.max(length, maxArrayLength);
            for (var j = 0; j < length; j++) {
                Object val = Array.get(values, j);
                val = conditionCasts.castToInputType(val);
                if (uniqueVals == null) {
                    uniqueVals = newUniqueValuesSet(val);
                }
                uniqueVals.add(val);
            }
        }
        uniqueKeysSize = uniqueVals == null ? 0 : uniqueVals.size();
    }

    private static Set<Object> newUniqueValuesSet(Object val) {
        if (NumberUtils.isObjectFloatPointNumber(val)) {
            if (val instanceof BigDecimal) {
                return new HashSet<>();
            } else {
                return new TreeSet<>(FloatTypeComparator.getInstance());
            }
        } else {
            return new HashSet<>();
        }
    }

    @Override
    protected IDomain<Object> indexedDomain(IBaseCondition condition) {
        var len = condition.getNumberOfRules();
        var list = new ArrayList<>(len);
        var set = HashSet.newHashSet(len);

        for (var ruleN = 0; ruleN < len; ruleN++) {
            if (condition.isEmpty(ruleN)) {
                continue;
            }
            var ary = condition.getParamValue(0, ruleN);

            var plen = Array.getLength(ary);

            for (var j = 0; j < plen; j++) {
                Object key = Array.get(ary, j);
                if (key == null || !set.add(key)) {
                    continue;
                }
                list.add(key);
            }
        }

        return new EnumDomain<>(list.toArray());
    }

}
