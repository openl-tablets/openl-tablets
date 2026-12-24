package org.openl.rules.dt.index;

import java.math.BigDecimal;
import java.nio.IntBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import lombok.Setter;
import org.jspecify.annotations.Nullable;

import org.openl.rules.dt.DecisionTableRuleNode;
import org.openl.rules.dt.DecisionTableRuleNodeBuilder;
import org.openl.rules.dt.algorithm.evaluator.FloatTypeComparator;
import org.openl.rules.dt.element.ConditionCasts;
import org.openl.rules.helpers.NumberUtils;

public class EqualsIndex extends ARuleIndex {

    private final Map<Object, DecisionTableRuleNode> valueNodes;

    public EqualsIndex(DecisionTableRuleNode emptyOrFormulaNodes,
                       Map<Object, DecisionTableRuleNode> valueNodes,
                       ConditionCasts conditionCasts) {
        super(emptyOrFormulaNodes, conditionCasts);
        this.valueNodes = Objects.requireNonNull(valueNodes, "valueNodes cannot be null");
    }

    @Override
    DecisionTableRuleNode findNodeInIndex(Object value) {
        if (value != null) {
            return valueNodes.get(value);
        }
        return null;
    }

    @Override
    public Iterable<DecisionTableRuleNode> nodes() {
        return valueNodes.values();
    }

    @Override
    public boolean isBlank() {
        return valueNodes.isEmpty();
    }

    /** A new map keyed by values like the given one: sorted for floating-point numbers, hashed for the rest. */
    public static <V> Map<Object, V> newValueMap(@Nullable Object value) {
        if (!NumberUtils.isObjectFloatPointNumber(value)) {
            return new HashMap<>();
        }
        return value instanceof BigDecimal ? new TreeMap<>() : new TreeMap<>(FloatTypeComparator.getInstance());
    }

    public static class Builder {
        private Map<Object, DecisionTableRuleNodeBuilder> map;
        private Map<Object, DecisionTableRuleNode> nodeMap;
        private final DecisionTableRuleNodeBuilder emptyBuilder = new DecisionTableRuleNodeBuilder();
        private boolean comparatorBasedMap;
        @Setter
        private ConditionCasts conditionCasts;

        public void putEmptyRule(int ruleN) {
            emptyBuilder.addRule(ruleN);
            if (map != null) {
                for (DecisionTableRuleNodeBuilder nodeBuilder : map.values()) {
                    nodeBuilder.addRule(ruleN);
                }
            }
        }

        public void putValueToRule(Object value, int ruleN) {
            if (comparatorBasedMap && !(value instanceof Comparable<?>)) {
                throw new IllegalArgumentException("Invalid state! Index based on comparable interface.");
            }
            if (map == null) {
                map = EqualsIndex.newValueMap(value);
                nodeMap = EqualsIndex.newValueMap(value);
                comparatorBasedMap = map instanceof TreeMap;
            }

            var builder = map.computeIfAbsent(value,
                    e -> new DecisionTableRuleNodeBuilder(emptyBuilder));

            builder.addRuleOnce(ruleN);
        }

        public EqualsIndex build() {
            if (map == null) {
                nodeMap = Map.of();
            } else {
                // The values of the same rules share one node: a buffer is equal by the numbers it holds
                var rulesToNode = new HashMap<IntBuffer, DecisionTableRuleNode>();
                for (Map.Entry<Object, DecisionTableRuleNodeBuilder> element : map.entrySet()) {
                    var rules = element.getValue().makeRulesAry();
                    var node = rulesToNode.computeIfAbsent(IntBuffer.wrap(rules),
                            key -> new DecisionTableRuleNode(rules));
                    nodeMap.put(element.getKey(), node);
                }
            }
            return new EqualsIndex(emptyBuilder.makeNode(), nodeMap, conditionCasts);
        }
    }
}
