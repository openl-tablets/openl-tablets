package org.openl.rules.dt.algorithm.evaluator;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.domain.IDomain;
import org.openl.domain.IIntIterator;
import org.openl.domain.IIntSelector;
import org.openl.rules.dt.DecisionTableRuleNode;
import org.openl.rules.dt.DecisionTableRuleNodeBuilder;
import org.openl.rules.dt.IBaseCondition;
import org.openl.rules.dt.element.ConditionHelper;
import org.openl.rules.dt.element.ICondition;
import org.openl.rules.dt.index.ARuleIndex;
import org.openl.rules.dt.index.EqualsIndex;
import org.openl.rules.dt.type.BooleanTypeAdaptor;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.util.ArrayElements;
import org.openl.vm.IRuntimeEnv;

/**
 * @author snshor
 */
@RequiredArgsConstructor
public class ContainsInOrNotInArrayIndexedEvaluator implements IConditionEvaluator {

    private final BooleanTypeAdaptor adaptor;

    // Validating an IN or NOT IN array condition needs a constraint expression the solver can evaluate.
    @SuppressWarnings("java:S1135")
    @Override
    public IOpenSourceCodeModule getFormalSourceCode(IBaseCondition condition) {
        // TODO fix
        throw new UnsupportedOperationException("Not implemented yet.");
    }

    @Override
    public IIntSelector getSelector(ICondition condition, Object target, Object[] params, IRuntimeEnv env) {

        var value = condition.getEvaluator().invoke(target, params, env);

        return new ContainsInOrNotInArraySelector(condition, value, target, params, this.adaptor, env);
    }

    @Override
    public boolean isIndexed() {
        return true;
    }

    /**
     * Builds an index from the values of the lists of the rules.
     *
     * <p>A value of a list leads to the rules that select it: those whose list has it and whose flag says "in", those
     * whose list lacks it and whose flag says "not in", and the rules with an empty list. Any other value leads to the
     * rules whose flag says "not in" and the rules with an empty list.
     */
    @Override
    public ARuleIndex makeIndex(ICondition condition, IIntIterator iterator) {
        if (iterator.size() < 1) {
            return null;
        }
        var rules = new ArrayList<Integer>();
        Object sample = null;
        while (iterator.hasNext()) {
            var ruleN = iterator.nextInt();
            rules.add(ruleN);
            if (sample == null) {
                sample = firstValue(condition, ruleN);
            }
        }

        var ruleValues = new HashMap<Integer, Set<Object>>();
        Map<Object, DecisionTableRuleNodeBuilder> builders = EqualsIndex.newValueMap(sample);
        for (var ruleN : rules) {
            var values = values(condition, ruleN, sample);
            if (values != null) {
                ruleValues.put(ruleN, values);
                values.forEach(value -> builders.computeIfAbsent(value, v -> new DecisionTableRuleNodeBuilder()));
            }
        }

        var emptyBuilder = new DecisionTableRuleNodeBuilder();
        for (var ruleN : rules) {
            var values = ruleValues.get(ruleN);
            // The flag of a rule that selects any value is not read
            addRule(ruleN, values, values != null && isIn(condition, ruleN), emptyBuilder, builders);
        }

        Map<Object, DecisionTableRuleNode> nodes = EqualsIndex.newValueMap(sample);
        builders.forEach((value, builder) -> nodes.put(value, builder.makeNode()));
        return new EqualsIndex(emptyBuilder.makeNode(), nodes, ConditionHelper.getConditionCastsWithNoCasts());
    }

    /** Adds the rule to the nodes of the values it selects, and of any other value if it selects that. */
    private static void addRule(int ruleN,
                                @Nullable Set<Object> values,
                                boolean in,
                                DecisionTableRuleNodeBuilder emptyBuilder,
                                Map<Object, DecisionTableRuleNodeBuilder> builders) {
        if (values == null) {
            emptyBuilder.addRule(ruleN);
            builders.values().forEach(builder -> builder.addRule(ruleN));
        } else if (in) {
            values.forEach(value -> builders.get(value).addRule(ruleN));
        } else {
            emptyBuilder.addRule(ruleN);
            builders.forEach((value, builder) -> {
                if (!values.contains(value)) {
                    builder.addRule(ruleN);
                }
            });
        }
    }

    private boolean isIn(ICondition condition, int ruleN) {
        var isIn = condition.getParamValue(0, ruleN);
        return isIn == null || adaptor.extractBooleanValue(isIn);
    }

    /** The list of a rule, or {@code null} when the rule selects any value. */
    private static @Nullable Object list(ICondition condition, int ruleN) {
        return condition.isEmpty(ruleN) ? null : condition.getParamValue(1, ruleN);
    }

    private static @Nullable Object firstValue(ICondition condition, int ruleN) {
        var list = list(condition, ruleN);
        if (list == null) {
            return null;
        }
        var length = Array.getLength(list);
        for (var i = 0; i < length; i++) {
            var value = ArrayElements.get(list, i);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    /** The values of the list of a rule, or {@code null} when the rule selects any value. */
    private static @Nullable Set<Object> values(ICondition condition, int ruleN, @Nullable Object sample) {
        var list = list(condition, ruleN);
        if (list == null) {
            return null;
        }
        Set<Object> values = Collections.newSetFromMap(EqualsIndex.newValueMap(sample));
        var length = Array.getLength(list);
        for (var i = 0; i < length; i++) {
            var value = ArrayElements.get(list, i);
            if (value != null) {
                values.add(value);
            }
        }
        return values;
    }

    @Override
    public int countUniqueKeys(ICondition condition, IIntIterator it) {
        return 0;
    }

    @Override
    public IDomain<?> getRuleParameterDomain(IBaseCondition condition) {
        return null;
    }

    @Override
    public IDomain<?> getConditionParameterDomain(int paramIdx, IBaseCondition condition) {
        return null;
    }

    @Override
    public String getOptimizedSourceCode() {
        return null;
    }

    @Override
    public int getPriority() {
        return IConditionEvaluator.ARRAY2_CONDITION_PRIORITY;
    }
}
