package org.openl.rules.property;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;

import org.openl.binding.impl.module.ModuleOpenClass;
import org.openl.rules.table.properties.TableProperties;
import org.openl.rules.vm.SimpleRulesVM;
import org.openl.types.impl.DynamicObject;

class PropertiesOpenFieldTest {

    /**
     * The module instance is shared by the calls running at once, so a read of a properties table leaves it as it
     * is.
     */
    @Test
    void readsThePropertiesWithoutChangingTheModuleInstance() {
        var properties = new TableProperties();
        var field = new PropertiesOpenField("props", properties, mock(ModuleOpenClass.class));
        var instance = new DynamicObject();
        var env = new SimpleRulesVM().getRuntimeEnv();

        assertSame(properties, field.get(instance, env));
        assertTrue(instance.getFieldValues().isEmpty());

        var other = new TableProperties();
        field.set(instance, other, env);
        assertSame(other, field.get(instance, env));
    }
}
