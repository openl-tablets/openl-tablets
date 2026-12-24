package org.openl.rules.dt.index;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

import org.openl.rules.dt.element.ConditionHelper;

/**
 * @author Yury Molchan
 */
class EqualsIndexTest {

    /** A column of lists: every value of the list A, B selects the same rules, so they share one node. */
    @Test
    void valuesOfTheSameRulesShareANode() {
        var builder = new EqualsIndex.Builder();
        builder.setConditionCasts(ConditionHelper.getConditionCastsWithNoCasts());
        builder.putValueToRule("A", 0);
        builder.putValueToRule("B", 0);
        builder.putEmptyRule(1);
        builder.putValueToRule("C", 2);
        var index = builder.build();

        var node = index.findNodeInIndex("A");
        assertArrayEquals(new int[]{0, 1}, node.getRules());
        assertSame(node, index.findNodeInIndex("B"));
        assertNotSame(node, index.findNodeInIndex("C"));
        assertArrayEquals(new int[]{1, 2}, index.findNodeInIndex("C").getRules());
    }
}
