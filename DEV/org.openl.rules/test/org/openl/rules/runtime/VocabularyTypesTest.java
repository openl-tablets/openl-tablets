package org.openl.rules.runtime;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Array;

import org.junit.jupiter.api.Test;

import org.openl.binding.impl.cast.OutsideOfValidDomainException;
import org.openl.rules.TestUtils;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.types.IOpenClass;
import org.openl.types.java.JavaOpenClass;
import org.openl.vm.SimpleRuntimeEnv;

/**
 * A module tells which of its types can hold a value of a vocabulary, and the arguments of the other types are not
 * looked into.
 *
 * @author Yury Molchan
 */
class VocabularyTypesTest {

    private static final String PLAIN = "test/rules/validation/Plain";
    private static final String VOCABULARY = "test/rules/validation/Vocabulary";

    @Test
    void aModuleWithoutVocabulariesHasNoTypeToLookInto() {
        var module = module(PLAIN);
        var types = module.getVocabularyTypes();

        // Driver refers to itself, and Policy to arrays of the other datatypes
        assertFalse(types.mayHold(module.findType("Driver")));
        assertFalse(types.mayHold(module.findType("Policy")));
        assertFalse(types.mayHold(module.findType("Policy").getArrayType(2)));
        assertFalse(types.mayHold(JavaOpenClass.STRING));
    }

    @Test
    void aDatatypeHoldsAVocabularyThroughADatatypeThatExtendsItsField() {
        var module = module(VOCABULARY);
        var types = module.getVocabularyTypes();

        assertTrue(types.mayHold(module.findType("Fuel")));
        assertTrue(types.mayHold(module.findType("Truck")));
        // A vehicle can be a truck, and a policy holds vehicles
        assertTrue(types.mayHold(module.findType("Vehicle")));
        assertTrue(types.mayHold(module.findType("Policy").getArrayType(1)));
        assertFalse(types.mayHold(module.findType("Driver")));
    }

    @Test
    void theValueOfAVocabularyIsCheckedInsideAnArgument() throws ReflectiveOperationException {
        var module = module(VOCABULARY);
        var method = module.getMethods().stream().filter(m -> "firstPoints".equals(m.getName())).findFirst().orElseThrow();

        var signature = method.getSignature();
        var env = new SimpleRuntimeEnv();
        var valid = new Object[]{policy(module, "Diesel")};
        assertDoesNotThrow(() -> ValidationHandler.validateArguments(signature, module, env, valid));
        var invalid = new Object[]{policy(module, "Coal")};
        assertThrows(OutsideOfValidDomainException.class,
                () -> ValidationHandler.validateArguments(signature, module, env, invalid));
    }

    @Test
    void aRuleOfAModuleWithoutVocabulariesStillRuns() throws ReflectiveOperationException {
        var factory = new org.openl.rules.runtime.RulesEngineFactory<>(PLAIN);
        factory.setExecutionMode(true);
        var module = (XlsModuleOpenClass) factory.getCompiledOpenClass().getOpenClass();
        var driver = newInstance(module.findType("Driver"));
        set(driver, "setPoints", Integer.class, 7);
        var policy = newInstance(module.findType("Policy"));
        set(policy, "setDrivers", driver.getClass().arrayType(), arrayOf(driver));

        assertEquals(7, (Integer) TestUtils.invoke(factory.newEngineInstance(), "firstPoints", policy));
    }

    private static Object policy(XlsModuleOpenClass module, String fuel) throws ReflectiveOperationException {
        var truck = newInstance(module.findType("Truck"));
        set(truck, "setFuel", String.class, fuel);
        var vehicles = Array.newInstance(module.findType("Vehicle").getInstanceClass(), 1);
        Array.set(vehicles, 0, truck);
        var policy = newInstance(module.findType("Policy"));
        set(policy, "setVehicles", vehicles.getClass(), vehicles);
        return policy;
    }

    private static Object arrayOf(Object element) {
        var array = Array.newInstance(element.getClass(), 1);
        Array.set(array, 0, element);
        return array;
    }

    private static Object newInstance(IOpenClass type) throws ReflectiveOperationException {
        return type.getInstanceClass().getConstructor().newInstance();
    }

    private static void set(Object bean, String setter, Class<?> type, Object value)
            throws ReflectiveOperationException {
        bean.getClass().getMethod(setter, type).invoke(bean, value);
    }

    private static XlsModuleOpenClass module(String path) {
        var factory = new org.openl.rules.runtime.RulesEngineFactory<>(path);
        factory.setExecutionMode(true);
        var compiled = factory.getCompiledOpenClass();
        assertFalse(compiled.hasErrors(), () -> compiled.getAllMessages().toString());
        return (XlsModuleOpenClass) compiled.getOpenClass();
    }
}
