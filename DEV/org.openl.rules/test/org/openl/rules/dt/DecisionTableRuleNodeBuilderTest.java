package org.openl.rules.dt;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

/**
 * @author Yury Molchan
 */
class DecisionTableRuleNodeBuilderTest {

    @Test
    void keepsTheRulesInTheOrderTheyAreAdded() {
        var builder = new DecisionTableRuleNodeBuilder();
        assertArrayEquals(new int[0], builder.makeRulesAry());

        IntStream.range(0, 1000).forEach(builder::addRule);

        assertArrayEquals(IntStream.range(0, 1000).toArray(), builder.makeRulesAry());
        assertArrayEquals(IntStream.range(0, 1000).toArray(), builder.makeNode().getRules());
    }

    @Test
    void addsTheSameRuleOnce() {
        var builder = new DecisionTableRuleNodeBuilder();
        for (var rule : new int[]{0, 0, 1000, 1000, 1001, 1000}) {
            builder.addRuleOnce(rule);
        }

        assertArrayEquals(new int[]{0, 1000, 1001, 1000}, builder.makeRulesAry());
    }

    @Test
    void startsWithTheRulesOfAnotherOneAndDoesNotChangeThem() {
        var blank = new DecisionTableRuleNodeBuilder();
        blank.addRule(1);
        blank.addRule(2);

        var builder = new DecisionTableRuleNodeBuilder(blank);
        builder.addRuleOnce(2);
        builder.addRule(3);
        blank.addRule(4);

        assertArrayEquals(new int[]{1, 2, 3}, builder.makeRulesAry());
        assertArrayEquals(new int[]{1, 2, 4}, blank.makeRulesAry());
    }
}
