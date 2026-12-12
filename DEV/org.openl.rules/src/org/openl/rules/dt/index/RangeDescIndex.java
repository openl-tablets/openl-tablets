package org.openl.rules.dt.index;

import java.util.List;
import java.util.function.Function;

import org.openl.rules.dt.DecisionTableRuleNode;
import org.openl.rules.dt.algorithm.evaluator.ARangeIndexEvaluator.IndexNode;

/**
 * Finds the rules whose upper bound is above a value: the bounds go up, and a value matches the rules of the bounds
 * after it, and the rules with no bound.
 */
public class RangeDescIndex extends RangeAscIndex {

    public RangeDescIndex(DecisionTableRuleNode nextNode,
                          List<IndexNode> index,
                          Function<Object, IndexNode> toIndexNode,
                          int[] emptyRules) {
        super(nextNode, index, toIndexNode, emptyRules, true);
    }
}
