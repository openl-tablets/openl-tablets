package org.openl.rules.dt;

import java.util.Arrays;

import lombok.NoArgsConstructor;

/** Gathers the numbers of the rules of a node of an index, in the order they are added. */
@NoArgsConstructor
public class DecisionTableRuleNodeBuilder {

    private static final int INITIAL_CAPACITY = 4;

    // Grown when it is full. Most nodes of an index hold a rule or two, and a few hold all the rules of a table.
    private int[] rules = DecisionTableRuleNode.ZERO_ARRAY;
    private int size;

    public DecisionTableRuleNodeBuilder(DecisionTableRuleNodeBuilder emptyBuilder) {
        this.rules = emptyBuilder.makeRulesAry();
        this.size = rules.length;
    }

    public void addRule(int rule) {
        if (size == rules.length) {
            rules = Arrays.copyOf(rules, Math.max(INITIAL_CAPACITY, size * 2));
        }
        rules[size++] = rule;
    }

    /**
     * Adds a rule unless it is the rule added last.
     *
     * <p>A rule whose cell lists the same value twice is added once for that value, so it is selected once.
     */
    public void addRuleOnce(int rule) {
        if (size == 0 || rules[size - 1] != rule) {
            addRule(rule);
        }
    }

    public DecisionTableRuleNode makeNode() {
        return new DecisionTableRuleNode(makeRulesAry());
    }

    public int[] makeRulesAry() {
        return size == 0 ? DecisionTableRuleNode.ZERO_ARRAY : Arrays.copyOf(rules, size);
    }
}
