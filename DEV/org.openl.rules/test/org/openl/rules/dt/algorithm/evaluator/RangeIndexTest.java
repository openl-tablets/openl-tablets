package org.openl.rules.dt.algorithm.evaluator;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import org.openl.rules.dt.DecisionTableRuleNode;
import org.openl.rules.dt.DecisionTableRuleNodeBuilder;
import org.openl.rules.dt.RangeIndexDecisionTableRuleNode;
import org.openl.rules.dt.algorithm.evaluator.ARangeIndexEvaluator.IndexNode;
import org.openl.rules.dt.index.CombinedRangeIndex;
import org.openl.rules.dt.index.RangeAscIndex;
import org.openl.rules.dt.index.RangeDescIndex;

/**
 * A range index finds the rules whose bounds hold a value, and the rules with no bound, among the rules found before.
 *
 * @author Yury Molchan
 */
class RangeIndexTest {

    private final SplittableRandom random = new SplittableRandom(2026);

    @Test
    void findsTheRulesOfSmallIndexes() {
        for (var table = 0; table < 300; table++) {
            check(1 + random.nextInt(40));
        }
    }

    @Test
    void findsTheRulesOfLargeIndexes() {
        for (var table = 0; table < 20; table++) {
            check(500 + random.nextInt(1500));
        }
    }

    @Test
    void findsTheRulesOfAFewOfManyRules() {
        // The rules of a part of a large table, such as the rules of one value of an equality condition
        for (var table = 0; table < 100; table++) {
            check(1 + random.nextInt(40), 100_000 + random.nextInt(1000));
        }
    }

    @Test
    void keepsTheRulesOfPlacesOnlyWhenTheyFit() {
        Long[] bounds = {1L, 2L, 3L};

        // The rules of a place a lookup finds first are kept and shared by the next lookups
        var dense = index(bounds, 0);
        assertSame(ruleSet(dense), ruleSet(dense));
        // The rules of a few of many rules would take too many words: each lookup makes its own
        var sparse = index(bounds, 100_000);
        assertNotSame(ruleSet(sparse), ruleSet(sparse));
    }

    private static RangeAscIndex index(Long[] bounds, int first) {
        var builder = new DecisionTableRuleNodeBuilder();
        for (var rule = 0; rule < bounds.length; rule++) {
            builder.addRule(first + rule);
        }
        var adaptor = new ARangeIndexEvaluator.RangeIndexNodeAdaptor(null);
        return new RangeAscIndex(builder.makeNode(), nodes(bounds, first), adaptor, empty(bounds, first));
    }

    private static BitSet ruleSet(RangeAscIndex index) {
        var found = index.findNode(null, null, null);
        assertArrayEquals(new int[0], found.getRules());
        return ((RangeIndexDecisionTableRuleNode) found).getRuleSet();
    }

    private void check(int rules) {
        check(rules, 0);
    }

    /** Checks an index of the given number of rules, numbered from the first one. */
    private void check(int rules, int first) {
        Long[] from = new Long[rules];
        Long[] to = new Long[rules];
        var builder = new DecisionTableRuleNodeBuilder();
        for (var rule = 0; rule < rules; rule++) {
            builder.addRule(first + rule);
            from[rule] = random.nextInt(5) == 0 ? null : (long) random.nextInt(rules / 2 + 3);
            to[rule] = random.nextInt(5) == 0 ? null : (long) random.nextInt(rules / 2 + 3);
        }
        var next = builder.makeNode();
        var adaptor = new ARangeIndexEvaluator.RangeIndexNodeAdaptor(null);
        var asc = new RangeAscIndex(next, nodes(from, first), adaptor, empty(from, first));
        var desc = new RangeDescIndex(next, nodes(to, first), adaptor, empty(to, first));
        var combined = new CombinedRangeIndex(asc, desc, next, null);
        var found = new ArrayList<DecisionTableRuleNode>();
        var foundRules = new ArrayList<int[]>();
        for (var lookup = 0; lookup < 60; lookup++) {
            var value = random.nextInt(8) == 0 ? null : (Object) (long) random.nextInt(-2, rules / 2 + 5);
            DecisionTableRuleNode previous = random.nextBoolean() ? null : previous(rules, first);
            var prev = previous == null ? null : ((RangeIndexDecisionTableRuleNode) previous).getRuleSet();
            int[] fromRules = expected(rules, first, r -> from[r] == null || value != null && from[r] <= (Long) value,
                prev);
            int[] toRules = expected(rules, first, r -> to[r] == null || value != null && to[r] > (Long) value, prev);
            int[] both = expected(rules,
                first,
                r -> contains(fromRules, first + r) && contains(toRules, first + r),
                null);

            var nodes = List.of(asc.findNode(value, null, previous),
                desc.findNode(value, null, previous),
                combined.findNode(value, null, previous));
            var rulesOfNodes = List.of(fromRules, toRules, both);
            for (var n = 0; n < nodes.size(); n++) {
                assertArrayEquals(rulesOfNodes.get(n), nodes.get(n).getRules());
            }
            found.addAll(nodes);
            foundRules.addAll(rulesOfNodes);
        }
        // The rules found are not changed by the later lookups
        for (var n = 0; n < found.size(); n++) {
            assertArrayEquals(foundRules.get(n), found.get(n).getRules());
        }
    }

    private DecisionTableRuleNode previous(int rules, int first) {
        var bits = new BitSet();
        for (var rule = 0; rule < rules; rule++) {
            if (random.nextInt(3) > 0) {
                bits.set(first + rule);
            }
        }
        return new RangeIndexDecisionTableRuleNode(bits, null);
    }

    private static boolean contains(int[] rules, int rule) {
        return java.util.Arrays.binarySearch(rules, rule) >= 0;
    }

    private static int[] expected(int rules, int first, java.util.function.IntPredicate matches, BitSet previous) {
        return IntStream.range(0, rules)
            .filter(matches)
            .map(r -> first + r)
            .filter(r -> previous == null || previous.get(r))
            .toArray();
    }

    @SuppressWarnings("unchecked")
    private static List<IndexNode> nodes(Long[] bounds, int first) {
        var byBound = new TreeMap<Long, List<Integer>>();
        for (var rule = 0; rule < bounds.length; rule++) {
            if (bounds[rule] != null) {
                byBound.computeIfAbsent(bounds[rule], b -> new ArrayList<>()).add(first + rule);
            }
        }
        var nodes = new ArrayList<IndexNode>();
        byBound.forEach((bound, rules) -> nodes.add(new IndexNode((Comparable<Object>) (Comparable<?>) bound,
            rules.stream().mapToInt(Integer::intValue).toArray())));
        return nodes;
    }

    private static int[] empty(Long[] bounds, int first) {
        return IntStream.range(0, bounds.length).filter(r -> bounds[r] == null).map(r -> first + r).toArray();
    }
}
