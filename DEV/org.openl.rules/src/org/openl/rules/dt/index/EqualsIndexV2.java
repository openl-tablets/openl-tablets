package org.openl.rules.dt.index;

import java.util.BitSet;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import lombok.Setter;
import org.jspecify.annotations.Nullable;

import org.openl.rules.dt.DecisionTableRuleNode;
import org.openl.rules.dt.DecisionTableRuleNodeBuilder;
import org.openl.rules.dt.EqualsIndexDecisionTableRuleNode;
import org.openl.rules.dt.IDecisionTableRuleNodeV2;
import org.openl.rules.dt.RangeIndexDecisionTableRuleNode;
import org.openl.rules.dt.element.ConditionCasts;

/**
 * A new implementation of Equals Index for decision tables.
 *
 * @author Vladyslav Pikus
 */
public class EqualsIndexV2 extends ARuleIndexV2 {

    /**
     * The share of the rules with a blank cell from which they are kept as a set of bits: one word of the set stands
     * for 64 rules, so joining it with the rules of a value costs less than merging two arrays of the rules.
     */
    private static final int DENSE_BLANKS_SHARE = 32;

    private final Map<Object, int[]> index;
    private final ConditionCasts conditionCasts;
    /** The rules with a blank cell, when they are many; {@code null} when they are few. */
    private final @Nullable BitSet blankRules;

    public EqualsIndexV2(DecisionTableRuleNode nextNode,
                         Map<Object, int[]> index,
                         int[] emptyRules,
                         ConditionCasts conditionCasts) {
        super(nextNode, emptyRules);
        this.index = Collections.unmodifiableMap(index);
        this.conditionCasts = Objects.requireNonNull(conditionCasts, "conditionCasts cannot be null");
        this.blankRules = emptyRules.length > rulesTotalSize / DENSE_BLANKS_SHARE ? ruleSetOf(emptyRules) : null;
    }

    private static BitSet ruleSetOf(int[] rules) {
        var ruleSet = new BitSet(rules.length == 0 ? 0 : rules[rules.length - 1] + 1);
        for (int ruleN : rules) {
            ruleSet.set(ruleN);
        }
        return ruleSet;
    }

    protected int[] findIndex(Object value) {
        int[] result = null;
        if (value != null) {
            value = conditionCasts.castToConditionType(value);
            result = index.get(value);
        }
        return result == null ? EMPTY_ARRAY : result;
    }

    @Override
    protected DecisionTableRuleNode findNode(Object value, DecisionTableRuleNode prevResult) {
        if (blankRules != null) {
            return new RangeIndexDecisionTableRuleNode(findRuleSet(value, prevResult), nextNode.getNextIndex());
        }
        return new EqualsIndexDecisionTableRuleNode(findRules(value, prevResult), nextNode.getNextIndex());
    }

    /**
     * The rules of the value and the rules with a blank cell, among the rules the conditions before have left.
     *
     * <p>The blank rules never change, so they are kept as a set and copied, instead of being merged with the rules
     * of the value on every call.
     */
    private BitSet findRuleSet(Object value, DecisionTableRuleNode prevResult) {
        var prevRules = prevResult instanceof IDecisionTableRuleNodeV2 prev ? prev.getRuleSet() : null;
        if (prevRules != null && prevRules.isEmpty()) {
            // no rule is left, so the value is not looked up: it may be one the column cannot be asked about
            return new BitSet();
        }
        var ruleSet = (BitSet) blankRules.clone();
        for (int ruleN : findIndex(value)) {
            ruleSet.set(ruleN);
        }
        if (prevRules != null) {
            ruleSet.and(prevRules);
        }
        return ruleSet;
    }

    private int[] findRules(Object value, DecisionTableRuleNode prevResult) {
        if (!(prevResult instanceof IDecisionTableRuleNodeV2)) {
            var rules = findIndex(value);
            rules = combineSortedArrays(rules, emptyRules);
            return rules;
        }
        return getResultAndIntersect(value, (IDecisionTableRuleNodeV2) prevResult);
    }

    private int[] getResultAndIntersect(Object value, IDecisionTableRuleNodeV2 prevResult) {
        var prevRes = prevResult.getRules();
        if (prevRes.length == 0) {
            return EMPTY_ARRAY;
        }
        var rules = findIndex(value);
        rules = combineSortedArrays(rules, emptyRules);
        return intersectionSortedArrays(rules, prevRes);
    }

    /**
     * Collects every rule of the index in the order of the table.
     *
     * <p>A rule is collected once even when it is registered under several values, as an array column does.
     */
    @Override
    protected int[] computeRules() {
        var rules = new BitSet();
        for (int[] arr : index.values()) {
            for (int ruleN : arr) {
                rules.set(ruleN);
            }
        }
        for (int ruleN : emptyRules) {
            rules.set(ruleN);
        }
        int[] result = new int[rules.cardinality()];
        var k = 0;
        for (var ruleN = rules.nextSetBit(0); ruleN >= 0; ruleN = rules.nextSetBit(ruleN + 1)) {
            result[k++] = ruleN;
        }
        return result;
    }

    /**
     * Combine two sorted arrays into one. Time Complexity: O(a.length + b.length)
     *
     * @param a first array.
     * @param b second array.
     * @return a new array instance. If first argument is empty, it returns second argument. If second is empty - first.
     */
    private static int[] combineSortedArrays(int[] a, int[] b) {
        if (a.length == 0) {
            return b;
        }
        if (b.length == 0) {
            return a;
        }
        int[] result = new int[a.length + b.length];
        int i = 0;
        int j = 0;
        int k = 0;
        while (i < a.length && j < b.length) {
            result[k++] = a[i] < b[j] ? a[i++] : b[j++];
        }
        if (i < a.length) {
            System.arraycopy(a, i, result, k, a.length - i);
        }
        if (j < b.length) {
            System.arraycopy(b, j, result, k, b.length - j);
        }
        return result;
    }

    /**
     * Find an intersection between two sorted arrays. Time Complexity: O(a.length + b.length)
     *
     * @param a first array
     * @param b second array
     * @return a new array which contains common elements
     */
    static int[] intersectionSortedArrays(int[] a, int[] b) {
        int[] result = new int[Math.min(a.length, b.length)];
        int i = 0;
        int j = 0;
        int k = 0;
        while (i < a.length && j < b.length) {
            if (a[i] < b[j]) {
                i++;
            } else if (b[j] < a[i]) {
                j++;
            } else {
                result[k++] = b[j++];
                i++;
            }
        }
        if (result.length != k) {
            int[] res = new int[k];
            System.arraycopy(result, 0, res, 0, k);
            return res;
        }
        return result;
    }

    public static class Builder {
        private final DecisionTableRuleNodeBuilder nextNodeBuilder = new DecisionTableRuleNodeBuilder();
        private final DecisionTableRuleNodeBuilder emptyBuilder = new DecisionTableRuleNodeBuilder();

        private Map<Object, DecisionTableRuleNodeBuilder> map;
        private Map<Object, int[]> result;
        private boolean comparatorBasedMap;

        @Setter
        private ConditionCasts conditionCasts;

        public void addRule(int ruleN) {
            nextNodeBuilder.addRule(ruleN);
        }

        public void putEmptyRule(int ruleN) {
            emptyBuilder.addRule(ruleN);
        }

        public void putValueToRule(Object value, int ruleN) {
            if (comparatorBasedMap && !(value instanceof Comparable<?>)) {
                throw new IllegalArgumentException("Invalid state! Index based on comparable interface.");
            }
            if (map == null) {
                map = EqualsIndex.newValueMap(value);
                result = EqualsIndex.newValueMap(value);
                comparatorBasedMap = map instanceof TreeMap;
            }

            var builder = map.computeIfAbsent(value, e -> new DecisionTableRuleNodeBuilder());

            builder.addRuleOnce(ruleN);
        }

        public EqualsIndexV2 build() {
            if (map == null) {
                result = Map.of();
            } else {
                for (Map.Entry<Object, DecisionTableRuleNodeBuilder> element : map.entrySet()) {
                    result.put(element.getKey(), element.getValue().makeRulesAry());
                }
            }

            return newIndex(nextNodeBuilder.makeNode(), result, emptyBuilder.makeRulesAry(), conditionCasts);
        }

        /**
         * Creates the index for the collected rules.
         *
         * <p>Subclasses return their own index kind built from the same collected data.
         */
        protected EqualsIndexV2 newIndex(DecisionTableRuleNode nextNode,
                                         Map<Object, int[]> index,
                                         int[] emptyRules,
                                         ConditionCasts conditionCasts) {
            return new EqualsIndexV2(nextNode, index, emptyRules, conditionCasts);
        }
    }

}
