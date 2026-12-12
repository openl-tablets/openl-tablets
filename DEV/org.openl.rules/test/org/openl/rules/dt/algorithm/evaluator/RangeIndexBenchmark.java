package org.openl.rules.dt.algorithm.evaluator;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;

import org.openl.rules.dt.DecisionTableRuleNode;
import org.openl.rules.dt.DecisionTableRuleNodeBuilder;
import org.openl.rules.dt.RangeIndexDecisionTableRuleNode;
import org.openl.rules.dt.algorithm.evaluator.ARangeIndexEvaluator.IndexNode;
import org.openl.rules.dt.index.CombinedRangeIndex;
import org.openl.rules.dt.index.RangeAscIndex;
import org.openl.rules.dt.index.RangeDescIndex;

/**
 * Looks up the rules of a decision table condition of a range, such as an age band, for 64 values.
 *
 * <p>Run it with the JMH annotation processor on the test class path; {@code -prof gc} adds the allocation.
 *
 * @author Yury Molchan
 */
@State(Scope.Thread)
@Fork(value = 2)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class RangeIndexBenchmark {

    @Param({"40", "2000"})
    private int rules;

    private CombinedRangeIndex index;
    private DecisionTableRuleNode previous;
    private final Object[] values = new Object[64];

    @Setup
    @SuppressWarnings("unchecked")
    public void setup() {
        var random = new SplittableRandom(7);
        var builder = new DecisionTableRuleNodeBuilder();
        var from = new TreeMap<Long, List<Integer>>();
        var to = new TreeMap<Long, List<Integer>>();
        var bits = new BitSet();
        for (var rule = 0; rule < rules; rule++) {
            builder.addRule(rule);
            // consecutive bands, as an age or an amount is split
            from.computeIfAbsent((long) rule * 10, b -> new ArrayList<>()).add(rule);
            to.computeIfAbsent((long) rule * 10 + 10, b -> new ArrayList<>()).add(rule);
            if (random.nextInt(4) > 0) {
                bits.set(rule);
            }
        }
        var next = builder.makeNode();
        var adaptor = new ARangeIndexEvaluator.RangeIndexNodeAdaptor(null);
        index = new CombinedRangeIndex(new RangeAscIndex(next, nodes(from), adaptor, new int[0]),
            new RangeDescIndex(next, nodes(to), adaptor, new int[0]), next, null);
        previous = new RangeIndexDecisionTableRuleNode(bits, null);
        for (var i = 0; i < values.length; i++) {
            values[i] = (long) random.nextInt(rules * 10);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<IndexNode> nodes(TreeMap<Long, List<Integer>> byBound) {
        var nodes = new ArrayList<IndexNode>();
        byBound.forEach((bound, ruleList) -> nodes.add(new IndexNode((Comparable<Object>) (Comparable<?>) bound,
            ruleList.stream().mapToInt(Integer::intValue).toArray())));
        return nodes;
    }

    @Benchmark
    public void firstCondition(Blackhole blackhole) {
        for (var value : values) {
            blackhole.consume(index.findNode(value, null, null).getRulesIterator().nextInt());
        }
    }

    @Benchmark
    public void afterAnotherCondition(Blackhole blackhole) {
        for (var value : values) {
            var rules = index.findNode(value, null, previous).getRulesIterator();
            blackhole.consume(rules.hasNext() ? rules.nextInt() : -1);
        }
    }

}
