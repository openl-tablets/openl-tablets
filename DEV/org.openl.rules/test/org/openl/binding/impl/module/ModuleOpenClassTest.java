package org.openl.binding.impl.module;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import java.util.Set;

import org.junit.jupiter.api.Test;

import org.openl.OpenL;
import org.openl.types.IOpenClass;
import org.openl.types.java.JavaOpenClass;

/**
 * @author Yury Molchan
 */
class ModuleOpenClassTest {

    private final ModuleOpenClass module = new ModuleOpenClass("Module", mock(OpenL.class));

    @Test
    void givesTheTypesAddedSoFarEachOnce() {
        assertEquals(Set.of(), module.getTypes());

        // A type is kept by its name and by its Java name
        module.addType(JavaOpenClass.STRING);
        assertEquals(Set.<IOpenClass>of(JavaOpenClass.STRING), module.getTypes());

        module.addType(JavaOpenClass.DOUBLE);
        assertEquals(Set.<IOpenClass>of(JavaOpenClass.STRING, JavaOpenClass.DOUBLE), module.getTypes());
    }

    @Test
    void givesTheSameSetUntilATypeIsAdded() {
        module.addType(JavaOpenClass.STRING);
        var types = module.getTypes();

        assertSame(types, module.getTypes());
        assertThrows(UnsupportedOperationException.class, () -> types.add(JavaOpenClass.DOUBLE));

        module.addType(JavaOpenClass.DOUBLE);
        assertEquals(1, types.size());
        assertEquals(2, module.getTypes().size());
    }
}
