package org.openl.rules.dt.index;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.function.Function;

import org.openl.rules.dt.DecisionTableRuleNode;
import org.openl.rules.dt.IDecisionTableRuleNodeV2;
import org.openl.rules.dt.RangeIndexDecisionTableRuleNode;
import org.openl.rules.dt.algorithm.evaluator.ARangeIndexEvaluator.IndexNode;

/**
 * Finds the rules whose lower bound is not above a value: the bounds go up, and a value matches the rules of the
 * bounds up to it, and the rules with no bound.
 *
 * <p>The rules a value matches are found by the place of the value among the bounds. An index keeps the rules of
 * some places, made at its first use: of every place when it is small, of every few places when it is large, so
 * that they take a few words of bits per rule. A lookup between kept places adds the bounds since the nearest one.
 * The kept rules are shared, never changed.
 *
 * <p>An index whose rules are a few of many rules of a table keeps nothing: the rules of even two places would take
 * more words than it may, so every lookup adds the bounds up to its place.
 */
public class RangeAscIndex extends ARuleIndexV2 {

    /** How many words of bits per rule of the index the kept rules may take. */
    private static final int KEPT_WORDS_PER_RULE = 4;

    /** The rules of every bound, bound after bound in the order of the bounds. */
    private final int[] boundRules;
    /** Where the rules of each bound start in {@link #boundRules}; the last entry is the end of the last bound. */
    private final int[] boundStarts;
    private final Function<Object, IndexNode> toIndexNode;
    /** The bounds of the index, in their order. */
    private final Comparable<Object>[] bounds;
    /** Whether a value matches the rules of the bounds after its place, instead of the ones before it. */
    private final boolean descending;
    /** The number of words of a set of the rules of the index. */
    private final int words;
    /** The number of places from one kept place to the next one; the last place is kept too. */
    private final int step;
    /** Whether the index keeps the rules of some places: the rules of the first and the last one fit its words. */
    private final boolean keepsRules;
    /** The rules of the kept places, by the number of the step; made at the first lookup. */
    // The array is filled before it is set and never changed after, so the volatile reference alone publishes it.
    @SuppressWarnings("java:S3077")
    private volatile BitSet[] kept;

    public RangeAscIndex(DecisionTableRuleNode nextNode,
                         List<IndexNode> index,
                         Function<Object, IndexNode> toIndexNode,
                         int[] emptyRules) {
        this(nextNode, index, toIndexNode, emptyRules, false);
    }

    @SuppressWarnings("unchecked")
    RangeAscIndex(DecisionTableRuleNode nextNode,
                  List<IndexNode> index,
                  Function<Object, IndexNode> toIndexNode,
                  int[] emptyRules,
                  boolean descending) {
        super(nextNode, emptyRules);
        this.boundStarts = new int[index.size() + 1];
        for (var i = 0; i < index.size(); i++) {
            boundStarts[i + 1] = boundStarts[i] + index.get(i).getRules().length;
        }
        this.boundRules = new int[boundStarts[index.size()]];
        for (var i = 0; i < index.size(); i++) {
            var rules = index.get(i).getRules();
            System.arraycopy(rules, 0, boundRules, boundStarts[i], rules.length);
        }
        this.toIndexNode = toIndexNode;
        this.descending = descending;
        this.bounds = index.stream().map(IndexNode::getValue).toArray(Comparable[]::new);
        var maxRule = -1;
        for (var rule : nextNode.getRules()) {
            maxRule = Math.max(maxRule, rule);
        }
        this.words = (maxRule >> 6) + 1;
        var budget = (long) KEPT_WORDS_PER_RULE * Math.max(1, rulesTotalSize);
        this.step = (int) Math.max(1, Math.ceilDiv((long) (bounds.length + 1) * words, budget));
        this.keepsRules = 2L * words <= budget;
    }

    /**
     * The place of a value among the bounds: the number of bounds that are not above it. No value has no bound
     * below it in an ascending index, and every bound below it in a descending one.
     */
    private int placeOf(Object value) {
        if (value == null || bounds.length == 0) {
            // there is no values in index to compare => no reason to search
            return descending ? bounds.length : 0;
        }
        // Converts value for binary search in index
        // Because different subclasses of Number are not comparable.
        var key = toIndexNode.apply(value).getValue();
        var low = 0;
        var high = bounds.length - 1;
        while (low <= high) {
            var middle = (low + high) >>> 1;
            var compared = compare(bounds[middle], key);
            if (compared < 0) {
                low = middle + 1;
            } else if (compared > 0) {
                high = middle - 1;
            } else {
                return middle + 1;
            }
        }
        return low;
    }

    /** Compares two bounds as {@link IndexNode#BY_VALUE} does: no bound comes first. */
    private static int compare(Comparable<Object> bound, Comparable<Object> key) {
        if (bound == null) {
            return key == null ? 0 : -1;
        }
        return key == null ? 1 : bound.compareTo(key);
    }

    @Override
    protected DecisionTableRuleNode findNode(Object value, DecisionTableRuleNode prevResult) {
        return new RangeIndexDecisionTableRuleNode(findRules(value, prevResult), nextNode.getNextIndex());
    }

    BitSet findRules(Object value, DecisionTableRuleNode prevResult) {
        if (prevResult instanceof IDecisionTableRuleNodeV2 previous) {
            return findRules(value, previous.getRuleSet());
        }
        return rulesOf(placeOf(value));
    }

    /** The rules a value matches among the rules found before. */
    BitSet findRules(Object value, BitSet previous) {
        if (previous.isEmpty()) {
            return previous;
        }
        var place = placeOf(value);
        var rules = rulesOf(place);
        var result = isKept(place) ? (BitSet) rules.clone() : rules;
        result.and(previous);
        return result;
    }

    /** The rules of a place: shared when the place is kept, a new set otherwise. */
    private BitSet rulesOf(int place) {
        if (!keepsRules) {
            // Grows only as far as the rules found
            var bits = withEmptyRules(new BitSet());
            addBounds(bits, descending ? place : 0, descending ? bounds.length : place);
            return bits;
        }
        var rules = kept;
        if (rules == null) {
            // Threads that meet here make the same rules: the first one made stays
            rules = makeKept();
            kept = rules;
        }
        var nearest = nearestKept(place);
        var base = rules[Math.ceilDiv(nearest, step)];
        if (nearest == place) {
            return base;
        }
        var bits = (BitSet) base.clone();
        addBounds(bits, Math.min(place, nearest), Math.max(place, nearest));
        return bits;
    }

    /** Whether the rules of a place are kept and shared. */
    private boolean isKept(int place) {
        return keepsRules && place == nearestKept(place);
    }

    /**
     * The kept place whose rules are a part of the rules of a place: the one before it in an ascending index, the
     * one after it in a descending one.
     */
    private int nearestKept(int place) {
        if (place == bounds.length) {
            // The last place is kept too
            return place;
        }
        if (descending) {
            return (int) Math.min(bounds.length, (long) Math.ceilDiv(place, step) * step);
        }
        return place / step * step;
    }

    private BitSet[] makeKept() {
        var places = bounds.length;
        var made = new BitSet[Math.ceilDiv(places, step) + 1];
        var bits = withEmptyRules(new BitSet(words << 6));
        for (var i = 0; i <= places; i++) {
            var place = descending ? places - i : i;
            if (place % step == 0 || place == places) {
                made[Math.ceilDiv(place, step)] = (BitSet) bits.clone();
            }
            if (i < places) {
                addBounds(bits, descending ? place - 1 : place, descending ? place : place + 1);
            }
        }
        return made;
    }

    /** Adds the rules with no bound to a set. */
    private BitSet withEmptyRules(BitSet bits) {
        for (int ruleN : emptyRules) {
            bits.set(ruleN);
        }
        return bits;
    }

    /** Adds the rules of the bounds from one place up to another one. */
    private void addBounds(BitSet bits, int from, int to) {
        for (var i = boundStarts[from]; i < boundStarts[to]; i++) {
            bits.set(boundRules[i]);
        }
    }

    @Override
    protected int[] computeRules() {
        int[] result = new int[rulesTotalSize];
        System.arraycopy(boundRules, 0, result, 0, boundRules.length);
        var k = boundRules.length;
        for (int ruleN : emptyRules) {
            result[k++] = ruleN;
        }
        Arrays.sort(result);
        return result;
    }
}
