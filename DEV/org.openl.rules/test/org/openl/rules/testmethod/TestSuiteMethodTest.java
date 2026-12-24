package org.openl.rules.testmethod;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.rules.vm.SimpleRulesVM;
import org.openl.types.IOpenClass;

/**
 * Checks that the method of a Test table is a method of its module with the properties of its table.
 *
 * @author Yury Molchan
 */
class TestSuiteMethodTest {

    // The rule f and its Test table fTest give the name Same.
    private static final String SRC = "test/rules/validation/UniqueNameOfTestTable.xlsx";

    @Test
    void describesItsTable() {
        var test = testOf(compile(false));

        assertEquals("fTest", test.getName());
        assertSame(test, test.getInfo());
        assertEquals("Same", test.getMethodProperties().getName());
        assertEquals("Same", test.getProperties().get("name"));
        assertEquals("UniqueNameOfTestTable", test.getModuleName());
        assertSame(test.getBoundNode().getTableSyntaxNode(), test.getSyntaxNode());
        assertEquals(test.getSyntaxNode().getUri(), test.getSourceUrl());
        assertTrue(test.getDependencies().getRulesMethods().stream().anyMatch(m -> "f".equals(m.getName())));
    }

    @Test
    void runsItsTestCases() {
        var results = run(compile(false));

        assertEquals(1, results.getNumberOfTestUnits());
        assertEquals(0, results.getNumberOfFailures());
    }

    @Test
    void isSkippedInExecutionMode() {
        assertNull(compile(true).getMethod("fTest", IOpenClass.EMPTY));
    }

    private static IOpenClass compile(boolean executionMode) {
        var factory = new RulesEngineFactory<>(SRC);
        factory.setExecutionMode(executionMode);
        return factory.getCompiledOpenClass().getOpenClassWithErrors();
    }

    private static TestSuiteMethod testOf(IOpenClass module) {
        return (TestSuiteMethod) module.getMethod("fTest", IOpenClass.EMPTY);
    }

    private static TestUnitsResults run(IOpenClass module) {
        var env = new SimpleRulesVM().getRuntimeEnv();
        return testOf(module).invoke(module.newInstance(env), new Object[0], env);
    }
}
