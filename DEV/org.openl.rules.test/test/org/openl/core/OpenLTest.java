package org.openl.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Locale;
import java.util.TimeZone;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.rules.project.instantiation.SimpleProjectEngineFactory;
import org.openl.rules.test.RulesInFolderTestRunner;
import org.openl.rules.testmethod.ProjectHelper;
import org.openl.rules.testmethod.TestSuiteMethod;
import org.openl.rules.testmethod.TestUnitsResults;
import org.openl.rules.vm.SimpleRulesVM;
import org.openl.types.IOpenClass;

final class OpenLTest {

    private static final String DIR = "test-resources/functionality/";
    private static final String FAILURES_DIR = "test-resources/expected-test-failures/";
    private Locale defaultLocale;
    private TimeZone defaultTimeZone;

    @BeforeEach
    void setupLocale() {
        defaultLocale = Locale.getDefault();
        defaultTimeZone = TimeZone.getDefault();
        Locale.setDefault(Locale.US);
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
    }

    @AfterEach
    void restoreLocale() {
        Locale.setDefault(defaultLocale);
        TimeZone.setDefault(defaultTimeZone);
    }

    @Test
    void checkTestBehavior() throws Exception {
        var simpleProjectEngineFactoryBuilder = new SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder<>();
        SimpleProjectEngineFactory<Object> simpleProjectEngineFactory = simpleProjectEngineFactoryBuilder
                .setExecutionMode(false)
                .setProject("test-resources/check-openl-test")
                .build();
        var openClass = simpleProjectEngineFactory.getCompiledOpenClass().getOpenClass();

        TestSuiteMethod[] tests = ProjectHelper.allTesters(openClass);
        assertEquals(2, tests.length);
        {
            var method = openClass.getMethod("HelloTest12", IOpenClass.EMPTY);
            assertNotNull(method);
            assertInstanceOf(TestSuiteMethod.class, method);
            var testSuiteMethod = (TestSuiteMethod) method;
            assertEquals("Main", testSuiteMethod.getModuleName(), "Module name must be initialized");
            var instance = openClass.newInstance(new SimpleRulesVM().getRuntimeEnv());
            var result = testSuiteMethod.invoke(instance, new Object[]{}, new SimpleRulesVM().getRuntimeEnv());
            assertInstanceOf(TestUnitsResults.class, result);
            var testUnitsResults = (TestUnitsResults) result;
            assertEquals("HelloTest12()", testUnitsResults.getName(), "Unexpected test name");
            assertTrue(testUnitsResults.getExecutionTime() > 0, "Unexpected execution time");
            assertTrue(testUnitsResults.hasContext(), "Should have a context");
            assertEquals(19, testUnitsResults.getNumberOfTestUnits(), "Unexpected number of test cases");
            assertEquals(11, testUnitsResults.getNumberOfFailures(), "Unexpected number of failures");
            assertEquals(1, testUnitsResults.getNumberOfErrors(), "Unexpected number of errors");
            assertEquals(10, testUnitsResults.getNumberOfAssertionFailures(), "Unexpected number of assertions");
        }

        {
            var method = openClass.getMethod("GreetingTest", IOpenClass.EMPTY);
            assertNotNull(method);
            assertInstanceOf(TestSuiteMethod.class, method);
            var testSuiteMethod = (TestSuiteMethod) method;
            assertEquals("Second Module", testSuiteMethod.getModuleName(), "Module name must be initialized");
            var instance = openClass.newInstance(new SimpleRulesVM().getRuntimeEnv());
            var result = testSuiteMethod.invoke(instance, new Object[]{}, new SimpleRulesVM().getRuntimeEnv());
            assertInstanceOf(TestUnitsResults.class, result);
            var testUnitsResults = (TestUnitsResults) result;
            assertEquals("GreetingTest()", testUnitsResults.getName(), "Unexpected test name");
            assertTrue(testUnitsResults.getExecutionTime() > 0, "Unexpected execution time");
            assertFalse(testUnitsResults.hasContext(), "Should not have a context");
            assertEquals(4, testUnitsResults.getNumberOfTestUnits(), "Unexpected number of test cases");
            assertEquals(0, testUnitsResults.getNumberOfFailures(), "Unexpected number of failures");
            assertEquals(0, testUnitsResults.getNumberOfErrors(), "Unexpected number of errors");
            assertEquals(0, testUnitsResults.getNumberOfAssertionFailures(), "Unexpected number of assertions");
        }

    }

    @Test
    void testAllFailures() {
        final var rulesInFolderTestRunner = new RulesInFolderTestRunner(true, false);
        assertFalse(rulesInFolderTestRunner.run(FAILURES_DIR), "Test is failed.");
    }

    @Test
    void testAll() {
        final var rulesInFolderTestRunner = new RulesInFolderTestRunner(false, false);
        assertFalse(rulesInFolderTestRunner.run(DIR), "Test is failed.");
    }

    @Test
    void testAllInExecutionMode() {
        final var rulesInFolderTestRunner = new RulesInFolderTestRunner(false, true);
        assertFalse(rulesInFolderTestRunner.run(DIR), "Test is failed.");
    }
}
