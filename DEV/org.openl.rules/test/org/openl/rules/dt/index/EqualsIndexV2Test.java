package org.openl.rules.dt.index;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.SplittableRandom;
import java.util.stream.IntStream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.rules.dt.DecisionTableRuleNode;
import org.openl.rules.dt.element.ConditionCasts;

/**
 * An equality condition with blank cells leaves the rules of the value and the rules with a blank cell, whether the
 * blank rules are few or many.
 *
 * @author Yury Molchan
 */
class EqualsIndexV2Test {

    private static final int RULES = 500;
    private static final String[] VALUES = {"A", "B", "C", "D"};

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 40, 100})
    void leavesTheRulesOfTheValueAndTheBlankOnes(int blankPercent) {
        var first = cells(blankPercent, 3);
        var second = cells(blankPercent, 11);
        var firstIndex = index(first);
        var secondIndex = index(second);

        for (var value : new String[]{"A", "D", "none", null}) {
            var afterFirst = firstIndex.findNode(value, null, null);
            assertArrayEquals(matching(first, value, null), rulesOf(afterFirst), "first " + value);
            for (var next : new String[]{"B", "none", null}) {
                var afterSecond = secondIndex.findNode(next, null, afterFirst);
                assertArrayEquals(matching(second, next, rulesOf(afterFirst)), rulesOf(afterSecond), value + next);
            }
        }
    }

    /** The cell of each rule: a value, or {@code null} for a blank one. */
    private static String[] cells(int blankPercent, long seed) {
        var random = new SplittableRandom(seed);
        var cells = new String[RULES];
        for (var rule = 0; rule < RULES; rule++) {
            cells[rule] = random.nextInt(100) < blankPercent ? null : VALUES[random.nextInt(VALUES.length)];
        }
        return cells;
    }

    private static EqualsIndexV2 index(String[] cells) {
        var casts = mock(ConditionCasts.class);
        when(casts.castToConditionType(any())).thenAnswer(call -> call.getArgument(0));
        var builder = new EqualsIndexV2.Builder();
        builder.setConditionCasts(casts);
        for (var rule = 0; rule < cells.length; rule++) {
            builder.addRule(rule);
            if (cells[rule] == null) {
                builder.putEmptyRule(rule);
            } else {
                builder.putValueToRule(cells[rule], rule);
            }
        }
        return builder.build();
    }

    private static int[] matching(String[] cells, String value, int[] among) {
        var rules = among == null ? IntStream.range(0, cells.length) : IntStream.of(among);
        return rules.filter(rule -> cells[rule] == null || cells[rule].equals(value)).toArray();
    }

    private static int[] rulesOf(DecisionTableRuleNode node) {
        var rules = IntStream.builder();
        for (var iterator = node.getRulesIterator(); iterator.hasNext();) {
            rules.add(iterator.nextInt());
        }
        return rules.build().toArray();
    }
}
