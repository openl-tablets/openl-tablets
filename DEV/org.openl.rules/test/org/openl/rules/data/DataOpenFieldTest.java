package org.openl.rules.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import org.openl.binding.impl.module.ModuleOpenClass;
import org.openl.rules.vm.SimpleRulesVM;
import org.openl.types.impl.DynamicObject;
import org.openl.types.java.JavaOpenClass;

class DataOpenFieldTest {

    /**
     * The module instance is shared by the calls running at once, so a read of a data table leaves it as it is.
     */
    @Test
    void readsTheDataWithoutChangingTheModuleInstance() {
        var data = new String[]{"a", "b"};
        var table = mock(ITable.class, RETURNS_DEEP_STUBS);
        when(table.getDataModel().getName()).thenReturn("names");
        when(table.getDataModel().getType()).thenReturn(JavaOpenClass.STRING);
        when(table.getDataArray()).thenReturn(data);
        var field = new DataOpenField(table, mock(ModuleOpenClass.class));
        var instance = new DynamicObject();
        var env = new SimpleRulesVM().getRuntimeEnv();

        assertSame(data, field.get(instance, env));
        assertTrue(instance.getFieldValues().isEmpty());

        var other = new String[]{"c"};
        field.set(instance, other, env);
        assertSame(other, field.get(instance, env));
        assertEquals(1, instance.getFieldValues().size());
    }
}
