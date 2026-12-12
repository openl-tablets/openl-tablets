package org.openl.rules.dt;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.rules.dt.algorithm.evaluator.DefaultConditionEvaluator;
import org.openl.rules.dt.element.ICondition;
import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.types.IOpenClass;

/**
 * Checks what the functional tests of {@code EPBDS-16540_Alias_Column_Conditions.xlsx} compare.
 *
 * <p>The tables of the workbook come in pairs. The second table of a pair holds a formula in one cell, or checks its
 * columns in its expression. Its tests expect both tables of a pair to answer the same. The answers compare an index
 * with the rule by rule evaluation only while the engine gives the first table an indexed evaluator without formulas,
 * and checks the second one by its expression: every rule of it with the default evaluator, or the rules with a
 * formula beside an index of the other rules.
 */
class AliasColumnConditionIndexTest {

    private static final String SRC = "test-resources/functionality/EPBDS-16540_Alias_Column_Conditions.xlsx";

    private static IOpenClass openClass;

    @BeforeAll
    static void compile() {
        var factory = new RulesEngineFactory<>(SRC);
        factory.setExecutionMode(false);
        openClass = factory.getCompiledOpenClass().getOpenClass();
    }

    @ParameterizedTest
    @ValueSource(strings = { "inputArray", "columnArray", "equals", "simple", "simpleArray", "otherwise",
            "rangeColumns", "rangeExpression", "rangeSingle" })
    void onlyTheFirstTableOfAPairIsIndexed(String pair) {
        assertFalse(evaluatorOf(pair + "ThroughIndex") instanceof DefaultConditionEvaluator,
                pair + "ThroughIndex must be indexed");
        assertFalse(conditionOf(pair + "ThroughIndex").hasFormulas(), pair + "ThroughIndex must hold values only");
        assertTrue(evaluatorOf(pair + "RuleByRule") instanceof DefaultConditionEvaluator
                || conditionOf(pair + "RuleByRule").hasFormulas(),
                pair + "RuleByRule must be evaluated rule by rule, or its formulas must be");
    }

    /** The evaluator the engine gave the condition of the table. */
    private static IBaseConditionEvaluator evaluatorOf(String table) {
        return conditionOf(table).getConditionEvaluator();
    }

    private static ICondition conditionOf(String table) {
        var decisionTable = (DecisionTable) openClass.getMethods()
                .stream()
                .filter(method -> method.getName().equals(table))
                .findFirst()
                .orElseThrow()
                .getInfo();
        return (ICondition) decisionTable.getConditionRows()[0];
    }
}
