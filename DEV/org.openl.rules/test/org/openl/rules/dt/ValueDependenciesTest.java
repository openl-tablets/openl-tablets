package org.openl.rules.dt;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.types.impl.ExecutableMethod;

/**
 * A decision table depends on the rules that the formulas among its values call, in a single cell or in an array.
 *
 * @author Yury Molchan
 */
class ValueDependenciesTest {

    private static RulesEngineFactory<Object> factory;

    @BeforeAll
    static void compile() {
        factory = new RulesEngineFactory<>("test/rules/dt/ValueDependencies");
    }

    @Test
    void aFormulaInAValueAddsTheRuleItCalls() {
        assertEquals(List.of("rate"), rulesCalledBy("premium"));
    }

    @Test
    void aFormulaInAnArrayAddsTheRuleItCalls() throws ReflectiveOperationException {
        assertEquals(List.of("rate"), rulesCalledBy("codes"));
        var rules = factory.newEngineInstance();
        var codes = rules.getClass().getMethod("codes", String.class);
        assertArrayEquals(new Integer[] { 3, 20 }, (Integer[]) codes.invoke(rules, "S1"));
    }

    @Test
    void valuesWithoutFormulasAddNoRule() {
        assertTrue(rulesCalledBy("plain").isEmpty());
    }

    private static List<String> rulesCalledBy(String name) {
        var table = factory.getCompiledOpenClass().getOpenClass().getMethods().stream()
                .filter(DecisionTable.class::isInstance)
                .map(DecisionTable.class::cast)
                .filter(method -> method.getName().equals(name))
                .findFirst()
                .orElseThrow();
        return table.getDependencies().getRulesMethods().stream().map(ExecutableMethod::getName).sorted().toList();
    }
}
