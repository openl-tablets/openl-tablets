package org.openl.rules.dt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import org.openl.rules.dt.algorithm.evaluator.IConditionEvaluator;
import org.openl.rules.runtime.RulesEngineFactory;

/**
 * A condition with a formula in a cell finds the rules written as values in an index and checks the rules with a
 * formula one by one, in the order of the table.
 *
 * @author Yury Molchan
 */
class FormulaCellIndexTest {

    private static RulesEngineFactory<Object> factory;
    private static Object rules;

    @BeforeAll
    static void compile() {
        factory = new RulesEngineFactory<>("test/rules/dt/FormulaCells");
        factory.setExecutionMode(true);
        rules = factory.newEngineInstance();
    }

    @Test
    void aConditionOfValuesOrOfTwoBoundsWithAFormulaIsIndexed() {
        for (var method : factory.getCompiledOpenClass().getOpenClass().getMethods()) {
            if (method instanceof DecisionTable table && Set.of("byState", "byAges").contains(method.getName())) {
                for (var condition : table.getConditionRows()) {
                    assertTrue(condition.getConditionEvaluator() instanceof IConditionEvaluator evaluator
                            && evaluator.isIndexed(), method.getName() + "." + condition.getName());
                }
            }
        }
    }

    @Test
    void equalityFindsTheFirstRuleAmongFormulasAndValues() throws ReflectiveOperationException {
        // a formula before the rule of the same value, and after it
        assertEquals(1.0, byState("S0", 5));
        assertEquals(3.0, byState("S1", 5));
        // a formula alone, beside a blank cell
        assertEquals(6.0, byState("S2", 5));
        assertEquals(5.0, byState("S2", 15));
        assertEquals(5.0, byState("S3", 15));
        assertNull(byState("S3", 5));
        assertNull(byState(null, 5));
    }

    @Test
    void aRangeOfAFormulaIsCheckedRuleByRuleWithTheArgumentsOfTheCall() throws ReflectiveOperationException {
        assertEquals(1.0, byAge("S0", 5, 7));
        assertEquals(2.0, byAge("S0", 8, 7));
        assertEquals(4.0, byAge("S0", 12, 7));
        assertEquals(3.0, byAge("S1", 12, 50));
        assertEquals(4.0, byAge("S1", 25, 11));
        assertNull(byAge("S2", 12, 50));
    }

    @Test
    void decimalNumbersStayEqualWithinTheirTolerance() throws ReflectiveOperationException {
        var byLimit = rules.getClass().getMethod("byLimit", Double.class);
        assertEquals("one", byLimit.invoke(rules, 1.0));
        // a unit in the last place away from the second rule only
        assertEquals("next", byLimit.invoke(rules, 1.0000000000000004));
        assertEquals("formula", byLimit.invoke(rules, 2.5));
    }

    @Test
    void anArrayOfValuesFindsTheFirstRuleAmongFormulasAndValues() throws ReflectiveOperationException {
        var byCodes = rules.getClass().getMethod("byCodes", String.class);
        assertEquals("letters", byCodes.invoke(rules, "A"));
        assertEquals("letters", byCodes.invoke(rules, "B"));
        assertEquals("same", byCodes.invoke(rules, "C"));
    }

    @Test
    void twoBoundsFindTheFirstRuleAmongFormulasAndValues() throws ReflectiveOperationException {
        var byAges = rules.getClass().getMethod("byAges", String.class, Integer.class, Integer.class);
        // a formula in the lower bound, before the rules written as values
        assertEquals(1.0, byAges.invoke(rules, "S0", 5, 7));
        assertEquals(2.0, byAges.invoke(rules, "S0", 15, 7));
        // a formula in the upper bound that takes an argument of the call
        assertEquals(3.0, byAges.invoke(rules, "S1", 5, 7));
        assertEquals(4.0, byAges.invoke(rules, "S1", 12, 7));
        assertEquals(3.0, byAges.invoke(rules, "S1", 25, 50));
        // a formula beside a blank bound takes no value, as the expression does
        assertNull(byAges.invoke(rules, "S1", 8, 7));
        assertNull(byAges.invoke(rules, "S2", 45, 40));
        assertEquals(5.0, byAges.invoke(rules, "S2", 25, 99));
        assertNull(byAges.invoke(rules, "S2", 5, 99));
        // so does a rule written as values with one bound blank; a rule with both blank takes every value
        assertNull(byAges.invoke(rules, "S3", 35, 99));
        assertNull(byAges.invoke(rules, "S4", 5, 99));
        assertEquals(5.0, byAges.invoke(rules, "S4", 25, 99));
        assertEquals(9.0, byAges.invoke(rules, "S5", 5, 99));
    }

    private static Object byState(String state, Integer age) throws ReflectiveOperationException {
        return rules.getClass().getMethod("byState", String.class, Integer.class).invoke(rules, state, age);
    }

    private static Object byAge(String state, Integer age, Integer limit) throws ReflectiveOperationException {
        return rules.getClass()
                .getMethod("byAge", String.class, Integer.class, Integer.class)
                .invoke(rules, state, age, limit);
    }
}
