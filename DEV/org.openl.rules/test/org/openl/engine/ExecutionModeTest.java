package org.openl.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Calendar;

import org.junit.jupiter.api.Test;

import org.openl.rules.TestUtils;
import org.openl.rules.calc.Spreadsheet;
import org.openl.rules.calc.SpreadsheetResult;
import org.openl.rules.cmatch.ColumnMatch;
import org.openl.rules.context.DefaultRulesRuntimeContext;
import org.openl.rules.overload.OverloadTest.ITestI;
import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.rules.tbasic.Algorithm;
import org.openl.rules.types.OpenMethodDispatcher;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.IOpenMethod;
import org.openl.types.impl.CompositeMethod;
import org.openl.types.java.JavaOpenClass;

class ExecutionModeTest {
    @Test
    void testDTExecution() throws NoSuchMethodException, InvocationTargetException, IllegalAccessException {
        RulesEngineFactory<?> engineFactory = new RulesEngineFactory<>("./test/rules/Tutorial_4_Test.xls");
        engineFactory.setExecutionMode(true);
        Class<?> interfaceClass = engineFactory.getInterfaceClass();
        Method method = interfaceClass.getMethod("ageSurcharge", int.class);
        assertNotNull(method);
        Object instance = engineFactory.newEngineInstance();
        Object result = method.invoke(instance, 2);
        assertEquals(300.0, result);
    }

    @Test
    void testMethodExecution() throws NoSuchMethodException, InvocationTargetException, IllegalAccessException {
        RulesEngineFactory<?> engineFactory = new RulesEngineFactory<>("./test/rules/Tutorial_4_Test.xls");
        engineFactory.setExecutionMode(true);

        Class<?> interfaceClass = engineFactory.getInterfaceClass();
        Method method = interfaceClass.getMethod("currentYear");
        assertNotNull(method);
        Object instance = engineFactory.newEngineInstance();
        Object result = method.invoke(instance);
        assertEquals(Calendar.getInstance().get(Calendar.YEAR), result);
    }

    @Test
    void testTBasicExecution() throws NoSuchMethodException, InvocationTargetException, IllegalAccessException {
        RulesEngineFactory<?> engineFactory = new RulesEngineFactory<>("./test/rules/algorithm/Test_Factorial.xls");
        engineFactory.setExecutionMode(true);

        Class<?> interfaceClass = engineFactory.getInterfaceClass();
        Method method = interfaceClass.getMethod("modification", int.class);
        assertNotNull(method);
        Object instance = engineFactory.newEngineInstance();
        Object result = method.invoke(instance, 5);
        assertEquals(120, result);

        IOpenClass moduleOpenClass = engineFactory.getCompiledOpenClass().getOpenClass();
        IOpenMethod openMethod = moduleOpenClass.getMethod("modification", new IOpenClass[]{JavaOpenClass.INT});
        if (openMethod instanceof Algorithm algorithm1) {
            assertNull(algorithm1.getBoundNode());
        } else {
            if (openMethod instanceof OpenMethodDispatcher openMethodDispatcher) {
                for (IOpenMethod m : openMethodDispatcher.getCandidates()) {
                    if (m instanceof Algorithm algorithm) {
                        assertNull(algorithm.getBoundNode());
                    }
                }
            }
        }
    }

    @Test
    void testSpreadsheetExecution() throws NoSuchMethodException,
            InvocationTargetException,
            IllegalAccessException {
        RulesEngineFactory<?> engineFactory = new RulesEngineFactory<>(
                "./test/rules/calc1/SpreadsheetResult_SimpleBean_Test.xls");
        engineFactory.setExecutionMode(true);

        Class<?> interfaceClass = engineFactory.getInterfaceClass();
        Method method = interfaceClass.getMethod("calc");
        assertNotNull(method);
        Object instance = engineFactory.newEngineInstance();
        Object result = method.invoke(instance);
        assertEquals(375.0, result);

        IOpenClass moduleOpenClass = engineFactory.getCompiledOpenClass().getOpenClass();
        IOpenMethod openMethod = moduleOpenClass.getMethod("calc", IOpenClass.EMPTY);
        if (openMethod instanceof Spreadsheet spreadsheet1) {
            assertNull(spreadsheet1.getBoundNode());
        } else {
            if (openMethod instanceof OpenMethodDispatcher openMethodDispatcher) {
                for (IOpenMethod m : openMethodDispatcher.getCandidates()) {
                    if (m instanceof Spreadsheet spreadsheet) {
                        assertNull(spreadsheet.getBoundNode());
                    }
                }
            }
        }
    }

    @Test
    void testColumnMatchExecution() throws NoSuchMethodException,
            InvocationTargetException,
            IllegalAccessException {
        RulesEngineFactory<?> engineFactory = new RulesEngineFactory<>("./test/rules/cmatch1/match4-1.xls");
        engineFactory.setExecutionMode(true);

        Class<?> interfaceClass = engineFactory.getInterfaceClass();
        Method method = interfaceClass.getMethod("runColumnMatch", int.class, int.class, int.class, int.class);
        assertNotNull(method);
        Object instance = engineFactory.newEngineInstance();
        Object result = method.invoke(instance, 4, 3, 3, 2);
        assertEquals(91, result);

        IOpenClass moduleOpenClass = engineFactory.getCompiledOpenClass().getOpenClass();
        IOpenMethod openMethod = moduleOpenClass.getMethod("runColumnMatch",
                new IOpenClass[]{JavaOpenClass.INT, JavaOpenClass.INT, JavaOpenClass.INT, JavaOpenClass.INT});
        if (openMethod instanceof ColumnMatch match1) {
            assertNull(match1.getBoundNode());
        } else {
            if (openMethod instanceof OpenMethodDispatcher openMethodDispatcher) {
                for (IOpenMethod m : openMethodDispatcher.getCandidates()) {
                    if (m instanceof ColumnMatch match) {
                        assertNull(match.getBoundNode());
                    }
                }
            }
        }
    }

    @Test
    void testOverloaded() {
        RulesEngineFactory<ITestI> engineFactory = new RulesEngineFactory<>("test/rules/overload/Overload.xls",
                ITestI.class);
        engineFactory.setExecutionMode(true);

        var instance = engineFactory.newEngineInstance();

        var context = new DefaultRulesRuntimeContext();

        Calendar calendar = Calendar.getInstance();
        calendar.set(2003, 5, 15);

        context.setCurrentDate(calendar.getTime());

        Double res1 = instance.driverRiskScoreOverloadTest(context, "High Risk Driver");
        assertEquals(120.0, res1, 0);

        calendar.set(2008, 5, 15);
        context.setCurrentDate(calendar.getTime());

        Double res2 = instance.driverRiskScoreOverloadTest(context, "High Risk Driver");
        assertEquals(100.0, res2, 0);

        Double res3 = instance.driverRiskScoreNoOverloadTest(context, "High Risk Driver");
        assertEquals(200.0, res3, 0);
    }

    @Test
    void testSkipedTables() {
        // in execution mode test tables and run tables have to be skipped
        RulesEngineFactory<?> engineFactory = new RulesEngineFactory<>(
                "./test/rules/testmethod/UserExceptionTest.xlsx");
        engineFactory.setExecutionMode(true);
        IOpenClass moduleOpenClass = engineFactory.getCompiledOpenClass().getOpenClass();
        IOpenField testMethod = moduleOpenClass.getField("driverRiskTest1");
        assertNull(testMethod);
        RulesEngineFactory<?> factory2 = new RulesEngineFactory<>("./test/rules/overload/RunMethodOverloadSupport.xls");
        factory2.setExecutionMode(true);
        IOpenClass moduleOpenClass2 = factory2.getCompiledOpenClass().getOpenClass();
        IOpenField runMethod = moduleOpenClass2.getField("driverRiskTest");
        assertNull(runMethod);
    }

    @Test
    void testRuntimeErrors() {
        assertThrows(InvocationTargetException.class, () -> {
            RulesEngineFactory<?> engineFactory = new RulesEngineFactory<>("./test/rules/dt/RuntimeErrorTest.xls");
            engineFactory.setExecutionMode(true);

            IOpenClass moduleOpenClass = engineFactory.getCompiledOpenClass().getOpenClass();
            IOpenMethod methodWithError = moduleOpenClass.getMethod("npe",
                    new IOpenClass[]{JavaOpenClass.getOpenClass(Integer.class)});
            assertNotNull(methodWithError);

            Class<?> interfaceClass = engineFactory.getInterfaceClass();
            Method method = interfaceClass.getMethod("npe", Integer.class);
            assertNotNull(method);
            Object instance = engineFactory.newEngineInstance();
            method.invoke(instance, new Object[]{null});
        });
    }

    /** A formula of a Spreadsheet keeps no syntax node in the execution mode, and still computes its cell. */
    @Test
    void spreadsheetFormulasKeepNoSyntaxNodes() {
        var engineFactory = new RulesEngineFactory<>("test/rules/markdown/Greetings");
        engineFactory.setExecutionMode(true);
        var formulas = 0;
        for (var method : engineFactory.getCompiledOpenClass().getOpenClass().getMethods()) {
            if (method instanceof Spreadsheet spreadsheet) {
                for (var row : spreadsheet.getCells()) {
                    for (var cell : row) {
                        if (cell.getMethod() instanceof CompositeMethod formula) {
                            formulas++;
                            assertNull(formula.getMethodBodyBoundNode(), cell::toString);
                        }
                    }
                }
            }
        }
        assertEquals(3, formulas);

        var rules = engineFactory.newEngineInstance();
        Object[] drivers = TestUtils.invoke(rules, "getDrivers");
        SpreadsheetResult premium = TestUtils.invoke(rules, "premium", drivers[0]);
        assertNotNull(premium.getFieldValue("$Total"));
    }
}
