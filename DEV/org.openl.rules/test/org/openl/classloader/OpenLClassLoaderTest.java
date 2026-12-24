package org.openl.classloader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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

    /** A Groovy source is found in what is added to the class loader after the class was looked up without success. */
    @Test
    void aSourceAddedAfterAFailedLookupIsFound(@TempDir Path folder) throws Exception {
        var empty = Files.createDirectory(folder.resolve("empty"));
        var first = Files.createDirectory(folder.resolve("first"));
        var second = Files.createDirectory(folder.resolve("second"));
        Files.writeString(first.resolve("LateInFolder.groovy"), "class LateInFolder {}");
        Files.writeString(second.resolve("LateInBundle.groovy"), "class LateInBundle {}");
        try (var loader = new OpenLClassLoader(new URL[]{empty.toUri().toURL()}, getClass().getClassLoader());
             var bundle = new OpenLClassLoader(new URL[]{second.toUri().toURL()}, getClass().getClassLoader())) {
            assertThrows(ClassNotFoundException.class, () -> loader.loadClass("LateInFolder"));
            assertThrows(ClassNotFoundException.class, () -> loader.loadClass("LateInBundle"));

            loader.addURL(first.toUri().toURL());
            assertEquals("LateInFolder", loader.loadClass("LateInFolder").getName());
            assertThrows(ClassNotFoundException.class, () -> loader.loadClass("LateInBundle"));

            loader.addClassLoader(bundle);
            assertEquals("LateInBundle", loader.loadClass("LateInBundle").getName());
        }
    }

    /** A class loader added keeps the names it found no source for itself, whatever its kind. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aSourceWrittenIntoAnAddedClassLoaderIsFoundOnceForgotten(boolean plain, @TempDir Path folder)
            throws Exception {
        var urls = new URL[]{folder.toUri().toURL()};
        var parent = getClass().getClassLoader();
        try (var loader = new OpenLClassLoader(parent);
             var added = plain ? new URLClassLoader(urls, parent) : new OpenLClassLoader(urls, parent)) {
            loader.addClassLoader(added);
            assertThrows(ClassNotFoundException.class, () -> loader.loadClass("LateInAdded"));

            Files.writeString(folder.resolve("LateInAdded.groovy"), "class LateInAdded {}");
            loader.forgetAbsentSources();

            assertEquals("LateInAdded", loader.loadClass("LateInAdded").getName());
        }
    }

    /** The classpath is searched for the source of a class once, until the names without a source are forgotten. */
    @Test
    void anAbsentSourceIsLookedUpOnce() throws Exception {
        var lookups = new ArrayList<String>();
        var source = URI.create("file:/Present.groovy").toURL();
        var sources = new JaxrsBeanSkippingResourceLoader(name -> {
            lookups.add(name);
            return "Present".equals(name) ? source : null;
        });

        for (var i = 0; i < 2; i++) {
            assertNull(sources.loadGroovySource("Absent"));
            assertNull(sources.loadGroovySource("org.openl.jaxrs.Request"));
            assertSame(source, sources.loadGroovySource("Present"));
        }
        assertEquals(List.of("Absent", "Present", "Present"), lookups);

        sources.forgetAbsent();
        assertNull(sources.loadGroovySource("Absent"));
        assertEquals("Absent", lookups.getLast());
        assertEquals(4, lookups.size());
    }

    /** The classpath grows while a source is looked up on the former one: the next lookup searches the new one. */
    @Test
    void aSourceMissedWhileTheClasspathGrowsIsLookedUpAgain() throws Exception {
        var source = URI.create("file:/Late.groovy").toURL();
        var grown = new AtomicBoolean();
        var self = new AtomicReference<JaxrsBeanSkippingResourceLoader>();
        var sources = new JaxrsBeanSkippingResourceLoader(name -> {
            if (grown.getAndSet(true)) {
                return source;
            }
            self.get().forgetAbsent();
            return null;
        });
        self.set(sources);

        assertNull(sources.loadGroovySource("Late"));
        assertSame(source, sources.loadGroovySource("Late"));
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
