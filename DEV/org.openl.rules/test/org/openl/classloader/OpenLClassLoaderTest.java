package org.openl.classloader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Test;

import org.openl.rules.datatype.gen.JavaBeanClassBuilder;

class OpenLClassLoaderTest {

    private static final String NAME = "org.openl.generated.test.Generated";

    /**
     * A generated class is defined once, however many calls load it at the same time, and its name stays taken after
     * the loader has let its byte code go.
     */
    @Test
    void definesAGeneratedClassOnceForConcurrentLoads() throws Exception {
        var classLoader = new OpenLClassLoader(OpenLClassLoaderTest.class.getClassLoader());
        classLoader.addGeneratedClass(NAME, new JavaBeanClassBuilder(NAME).byteCode());
        var loads = new ArrayList<Callable<Class<?>>>();
        for (var i = 0; i < 64; i++) {
            loads.add(() -> classLoader.loadClass(NAME));
        }

        try (var executor = Executors.newFixedThreadPool(8)) {
            var first = classLoader.loadClass(NAME);
            for (var load : executor.invokeAll(loads)) {
                assertSame(first, load.get());
            }
            assertEquals(NAME, first.getName());
            assertSame(classLoader, first.getClassLoader());
        }
        assertSame(classLoader.loadClass(NAME), Class.forName(NAME, false, classLoader));
        assertThrows(OpenLGeneratedClassAlreadyDefinedException.class,
                () -> classLoader.addGeneratedClass(NAME, new byte[0]));
    }
}
