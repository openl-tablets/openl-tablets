package org.open.rules.model.scaffolding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

import org.openl.rules.model.scaffolding.StepModel;

class StepModelTest {

    @Test
    void testStepModel() {
        var numStep = new StepModel("num", "String", "0");
        var oneMoreNumStep = new StepModel("num", "String", "0");
        var sumStep = new StepModel("sum", "String", "0");
        var doubleNumStep = new StepModel("num", "Double", "0");
        var numWithValueStep = new StepModel("num", "String", "1");

        assertNotEquals(numStep, new Object());

        assertEquals(numStep, oneMoreNumStep);
        assertEquals(numStep.hashCode(), oneMoreNumStep.hashCode());

        assertNotEquals(numStep, sumStep);
        assertNotEquals(numStep.hashCode(), sumStep.hashCode());

        assertNotEquals(numStep, doubleNumStep);
        assertNotEquals(numStep.hashCode(), doubleNumStep.hashCode());

        assertNotEquals(numStep, numWithValueStep);
        assertNotEquals(numStep.hashCode(), numWithValueStep.hashCode());

        var probeStep = new StepModel("step", "String", "");
        probeStep.setName("probeStep");
        probeStep.setType("Object");
        probeStep.setValue("=new Object()");

        assertEquals("probeStep", probeStep.getName());
        assertEquals("Object", probeStep.getType());
        assertEquals("=new Object()", probeStep.getValue());
    }
}
