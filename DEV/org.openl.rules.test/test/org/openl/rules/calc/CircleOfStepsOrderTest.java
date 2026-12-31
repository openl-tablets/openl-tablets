package org.openl.rules.calc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

import org.openl.rules.project.instantiation.SimpleProjectEngineFactory;
import org.openl.types.IOpenClass;

/**
 * Checks that the types of steps that read each other in a circle do not depend on the order of the tables.
 *
 * <p>The project has the same circle twice, with its tables in the opposite order. A circle that agrees both on a
 * primitive type and on its wrapper takes the wrapper. No rule can tell the two apart, so the types are read here.
 */
class CircleOfStepsOrderTest {

    private static final String PROJECT = "test-resources/functionality/EPBDS-13426_Circle_In_Two_Orders";

    @Test
    void stepsHaveTheSameTypesInBothOrders() throws Exception {
        var compiled = new SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder<>()
                .setProject(PROJECT)
                .setExecutionMode(false)
                .build()
                .getCompiledOpenClass();
        assertFalse(compiled.hasErrors(), () -> compiled.getAllMessages().toString());
        var module = compiled.getOpenClass();

        assertEquals(Double[].class, typeOf(module, "Loan", "$Payments"));
        assertEquals(Double[].class, typeOf(module, "CarLoan", "$Payments"));
        assertEquals(Double[].class, typeOf(module, "Debt", "$Rests"));
        assertEquals(Double[].class, typeOf(module, "CarDebt", "$Rests"));
        assertEquals(Double[].class, typeOf(module, "Debt", "$Totals"));
        assertEquals(Double[].class, typeOf(module, "CarDebt", "$Totals"));
    }

    private static Class<?> typeOf(IOpenClass module, String spreadsheet, String step) {
        return module.findType("SpreadsheetResult" + spreadsheet).getField(step).getType().getInstanceClass();
    }
}
