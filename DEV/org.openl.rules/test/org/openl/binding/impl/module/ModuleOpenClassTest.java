package org.openl.binding.impl.module;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import org.openl.CompiledOpenClass;
import org.openl.OpenL;
import org.openl.dependency.CompiledDependency;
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

    @Test
    void dependsOnItselfAndOnTheModulesItReachesThroughOthers() {
        var shared = module("Shared");
        var left = module("Left", shared);
        var right = module("Right", shared);
        var top = module("Top", left, right);
        // The name does not make a module another one
        var other = module("Shared");

        assertTrue(top.isDependencyModule(top));
        assertTrue(top.isDependencyModule(left));
        assertTrue(top.isDependencyModule(right));
        assertTrue(top.isDependencyModule(shared));
        assertTrue(module.isDependencyModule(module));
        assertFalse(top.isDependencyModule(other));
        assertFalse(shared.isDependencyModule(top));
        assertFalse(left.isDependencyModule(right));
    }

    @Test
    void asksTheNewDependenciesWhenTheyAreSet() {
        var first = module("First");
        var second = module("Second");
        var top = module("Top", first);
        assertTrue(top.isDependencyModule(first));

        top.setDependencies(Set.of(dependency(second)));

        assertFalse(top.isDependencyModule(first));
        assertTrue(top.isDependencyModule(second));
    }

    private static ModuleOpenClass module(String name, ModuleOpenClass... dependencies) {
        var module = new ModuleOpenClass(name, mock(OpenL.class));
        module.setDependencies(Arrays.stream(dependencies)
                .map(ModuleOpenClassTest::dependency)
                .collect(Collectors.toSet()));
        return module;
    }

    private static CompiledDependency dependency(ModuleOpenClass module) {
        var compiled = mock(CompiledOpenClass.class);
        when(compiled.getOpenClassWithErrors()).thenReturn(module);
        var dependency = mock(CompiledDependency.class);
        when(dependency.getCompiledOpenClass()).thenReturn(compiled);
        return dependency;
    }
}
