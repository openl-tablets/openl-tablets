package org.openl.classloader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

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

    /**
     * A class loader of a module is read by the threads running its rules while a class loader is added to it, as
     * when the bean class of a spreadsheet result of another module is generated on demand.
     */
    @Test
    void aClassIsLookedUpWhileAnotherThreadAddsAClassLoader() throws Exception {
        try (var loader = new OpenLClassLoader(null)) {
            var adding = new AtomicBoolean(true);
            var lookups = CompletableFuture.runAsync(() -> {
                while (adding.get()) {
                    assertThrows(ClassNotFoundException.class, () -> loader.loadClass("org.openl.Missing"));
                    loader.getResource("missing.txt");
                }
            });
            try {
                for (var i = 0; i < 2_000 && !lookups.isDone(); i++) {
                    // An empty class loader finds nothing whether it is closed or not
                    try (var added = new URLClassLoader(new URL[0], null)) {
                        loader.addClassLoader(added);
                    }
                }
            } finally {
                adding.set(false);
            }

            lookups.join();
        }
    }

    @Test
    void aClassIsFoundInAnAddedClassLoader() throws Exception {
        try (var loader = new OpenLClassLoader(null)) {
            loader.addClassLoader(getClass().getClassLoader());

            assertEquals(getClass(), loader.loadClass(getClass().getName()));
        }
    }

    /** A generated class that cannot be defined is not found, with the reason it is not defined attached. */
    @Test
    void keepsTheReasonAGeneratedClassIsNotDefined() throws Exception {
        try (var classLoader = new OpenLClassLoader(null)) {
            // No class of a package of the JDK may be defined by an application
            var name = "java.generated.Bean";
            classLoader.addGeneratedClass(name, new JavaBeanClassBuilder(name).byteCode());

            var error = assertThrows(ClassNotFoundException.class, () -> classLoader.loadClass(name));

            assertInstanceOf(SecurityException.class, error.getSuppressed()[0]);
        }
    }
}
