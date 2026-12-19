package org.openl.rules.dt;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import org.openl.domain.IntArrayIterator;

/**
 * @author Yury Molchan
 */
class ActionInvokerTest {

    /** An action that answers the given value of each rule and nothing for any other rule. */
    private static IBaseAction action(boolean returns, boolean collects, Map<Integer, Object> values) {
        return (IBaseAction) Proxy.newProxyInstance(IBaseAction.class.getClassLoader(),
                new Class<?>[]{IBaseAction.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "executeAction" -> values.get((Integer) args[0]);
                    case "isReturnAction" -> returns;
                    case "isCollectReturnAction" -> collects;
                    case "isCollectReturnKeyAction" -> false;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    @Test
    void answersTheRuleThatReturnedOnlyWhenSeveralMatch() {
        var invoker = new ActionInvoker(new IntArrayIterator(new int[]{7, 9}),
                new IBaseAction[]{action(true, false, Map.of(7, 7, 9, 8))},
                false);

        assertEquals(7, invoker.invoke(null, new Object[0], null));
        assertArrayEquals(new int[]{7}, invoker.getResultRules());
        assertArrayEquals(new int[]{7, 9}, invoker.getRules());
    }

    @Test
    void skipsAMatchingRuleThatReturnsNothing() {
        var invoker = new ActionInvoker(new IntArrayIterator(new int[]{3, 5}),
                new IBaseAction[]{action(true, false, Map.of(5, "five"))},
                false);

        assertEquals("five", invoker.invoke(null, new Object[0], null));
        assertArrayEquals(new int[]{5}, invoker.getResultRules());
    }

    /**
     * Each action runs for the rules the earlier actions took from the iterator, and then for the rules left in it.
     * A return action runs only while no return action before it gave a result.
     */
    @Test
    void runsEveryActionForTheSameRulesUntilOneReturns() {
        var executed = new ArrayList<String>();
        var invoker = new ActionInvoker(new IntArrayIterator(new int[]{1, 2, 3, 4, 5, 6}),
                new IBaseAction[]{recording("first", 0, true, executed),
                        recording("second", 3, true, executed),
                        recording("third", 1, true, executed)},
                false);

        assertEquals("second", invoker.invoke(null, new Object[0], null));
        assertEquals(List.of("first1",
                "first2",
                "first3",
                "first4",
                "first5",
                "first6",
                "second1",
                "second2",
                "second3"), executed);
        assertArrayEquals(new int[]{3}, invoker.getResultRules());
        assertArrayEquals(new int[]{1, 2, 3, 4, 5, 6}, invoker.getRules());
    }

    /** The first return action gave the result, so the rules after its rule are not even taken for the next one. */
    @Test
    void calculatesNoReturnActionAfterTheOneThatReturned() {
        var executed = new ArrayList<String>();
        var rules = new IntArrayIterator(new int[]{1, 2, 3});
        var invoker = new ActionInvoker(rules,
                new IBaseAction[]{recording("first", 2, true, executed), recording("second", 1, true, executed)},
                false);

        assertEquals("first", invoker.invoke(null, new Object[0], null));
        assertEquals(List.of("first1", "first2"), executed);
        assertTrue(rules.hasNext());
        assertArrayEquals(new int[]{2}, invoker.getResultRules());
        assertArrayEquals(new int[]{1, 2, 3}, invoker.getRules());
    }

    /** An action that returns nothing, such as one that sets a field, runs for every rule after a return too. */
    @Test
    void runsAnActionThatIsNotAReturnAfterTheReturn() {
        var executed = new ArrayList<String>();
        var invoker = new ActionInvoker(new IntArrayIterator(new int[]{1, 2}),
                new IBaseAction[]{recording("return", 1, true, executed),
                        recording("action", 0, false, executed),
                        recording("skipped", 1, true, executed)},
                false);

        assertEquals("return", invoker.invoke(null, new Object[0], null));
        assertEquals(List.of("return1", "action1", "action2"), executed);
    }

    /**
     * An empty result is a valid one for a table that returns empty results, so it stops its return action, but the
     * next return action still runs: its result is the result of the table when it is not empty.
     */
    @Test
    void calculatesTheNextReturnActionAfterAnEmptyResult() {
        var executed = new ArrayList<String>();
        var invoker = new ActionInvoker(new IntArrayIterator(new int[]{1, 2}),
                new IBaseAction[]{recording("first", 0, true, executed), recording("second", 1, true, executed)},
                true);

        assertEquals("second", invoker.invoke(null, new Object[0], null));
        assertEquals(List.of("first1", "second1"), executed);
        assertArrayEquals(new int[]{1}, invoker.getResultRules());
    }

    /** An action that records the rules it runs for and answers its name for the given rule only. */
    private static IBaseAction recording(String name, int returningRule, boolean returns, List<String> executed) {
        return (IBaseAction) Proxy.newProxyInstance(IBaseAction.class.getClassLoader(),
                new Class<?>[]{IBaseAction.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "executeAction" -> {
                        executed.add(name + args[0]);
                        yield args[0].equals(returningRule) ? name : null;
                    }
                    case "isReturnAction" -> returns;
                    case "isCollectReturnAction", "isCollectReturnKeyAction" -> false;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    @Test
    void answersEveryMatchingRuleWhenNoneReturned() {
        var invoker = new ActionInvoker(new IntArrayIterator(new int[]{1, 2}),
                new IBaseAction[]{action(true, false, Map.of())},
                false);

        invoker.invoke(null, new Object[0], null);
        assertArrayEquals(new int[]{1, 2}, invoker.getResultRules());
    }
}
