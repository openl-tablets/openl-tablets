package org.openl.types.java;

import static org.awaitility.Awaitility.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Phaser;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import org.openl.classloader.OpenLClassLoader;

class JavaOpenClassCacheTest {

    @Test
    void givesTheSameOpenClassForAClass() {
        var openClass = JavaOpenClass.getOpenClass(JavaOpenClassCacheTest.class);

        assertSame(openClass, JavaOpenClass.getOpenClass(JavaOpenClassCacheTest.class));
    }

    @Test
    void givesOneTypeToTheThreadsThatAskForANewClassAtOnce() throws Exception {
        assertOneTypeForThreadsAtOnce(new Loader().load());
    }

    @Test
    void dropsTheTypesOfTheClassLoaderThatIsReset() throws Exception {
        var type = new Loader().load();
        var other = new Loader().load();
        var openClass = JavaOpenClass.getOpenClass(type);
        var otherOpenClass = JavaOpenClass.getOpenClass(other);

        JavaOpenClassCache.getInstance().resetClassloader(type.getClassLoader());

        assertNotSame(openClass, JavaOpenClass.getOpenClass(type));
        assertSame(otherOpenClass, JavaOpenClass.getOpenClass(other));

        // a type built again after a reset is dropped by the next reset too
        var rebuilt = JavaOpenClass.getOpenClass(type);
        JavaOpenClassCache.getInstance().resetClassloader(type.getClassLoader());
        assertNotSame(rebuilt, JavaOpenClass.getOpenClass(type));
    }

    @Test
    void dropsTheTypesOfTheClassLoadersThatAResetOpenLClassLoaderBundles() throws Exception {
        try (var bundled = new OpenLClassLoader(getClass().getClassLoader()) {
            Class<?> load() throws IOException {
                var code = Loader.code();
                return defineClass(Loaded.class.getName(), code, 0, code.length);
            }
        }; var bundle = new OpenLClassLoader(getClass().getClassLoader())) {
            var type = bundled.load();
            var openClass = JavaOpenClass.getOpenClass(type);
            bundle.addClassLoader(bundled);

            JavaOpenClassCache.getInstance().resetClassloader(bundle);

            assertNotSame(openClass, JavaOpenClass.getOpenClass(type));
        }
    }

    @Test
    void keepsTheTypesOfTheCommonJavaClassesThroughAReset() {
        var integer = JavaOpenClass.getOpenClass(Integer.class);

        JavaOpenClassCache.getInstance().resetClassloader(Integer.class.getClassLoader());

        assertSame(integer, JavaOpenClass.getOpenClass(Integer.class));
        assertSame(JavaOpenClass.INT, JavaOpenClass.getOpenClass(int.class));
        assertSame(JavaOpenClass.STRING, JavaOpenClass.getOpenClass(String.class));
    }

    /** Kept with a class of the JDK, a type would keep the engine in memory after it is undeployed. */
    @Test
    void keepsTheTypeOfAClassTheEngineDependsOnByTheEngine() {
        var jdkType = JavaOpenClass.getOpenClass(ArrayList.class);

        JavaOpenClassCache.getInstance().resetClassloader(ClassLoader.getPlatformClassLoader());

        assertSame(jdkType, JavaOpenClass.getOpenClass(ArrayList.class));
        assertSame(ArrayList.class, jdkType.getInstanceClass());
    }

    @Test
    void dropsTheTypesOfAClassLoaderApartFromTheEngineThatIsReset() throws Exception {
        var foreign = Loader.apartFromEngine().load();
        var other = Loader.apartFromEngine().load();
        var foreignType = JavaOpenClass.getOpenClass(foreign);
        var otherType = JavaOpenClass.getOpenClass(other);
        assertSame(foreignType, JavaOpenClass.getOpenClass(foreign));
        assertSame(foreign, foreignType.getInstanceClass());

        JavaOpenClassCache.getInstance().resetClassloader(foreign.getClassLoader());

        assertNotSame(foreignType, JavaOpenClass.getOpenClass(foreign));
        assertSame(otherType, JavaOpenClass.getOpenClass(other));
    }

    @Test
    void givesOneTypeToTheThreadsThatAskForAClassApartFromTheEngineAtOnce() throws Exception {
        assertOneTypeForThreadsAtOnce(Loader.apartFromEngine().load());
    }

    /** The engine must not hold a class loader that lives apart from it once that class loader is released. */
    @Test
    void letsAClassLoaderApartFromTheEngineGoAfterAReset() throws Exception {
        var loader = new WeakReference<>(loadApartAndReset());

        awaitCollected(loader);
    }

    private static ClassLoader loadApartAndReset() throws IOException {
        var type = Loader.apartFromEngine().load();
        assertSame(type, JavaOpenClass.getOpenClass(type).getInstanceClass());
        JavaOpenClassCache.getInstance().resetClassloader(type.getClassLoader());
        return type.getClassLoader();
    }

    @Test
    void givesOneTypeToTheThreadsThatAskForAClassOfTheJdkAtOnce() throws Exception {
        assertOneTypeForThreadsAtOnce(Phaser.class);
    }

    /** No reset is needed to free a class: its type must not keep the class loader alive. */
    @Test
    void letsATypeGoWithTheClassLoaderOfItsClass() throws Exception {
        var loader = new WeakReference<>(loadAndUse());

        awaitCollected(loader);
    }

    private static ClassLoader loadAndUse() throws IOException {
        var type = new Loader().load();
        var openClass = JavaOpenClass.getOpenClass(type);
        // Builds the methods the type keeps. The fields are left alone: the JDK reads them through its own cache of
        // bean properties, which lets a class go only when the memory runs low.
        assertEquals(1, openClass.getMethods().stream().filter(method -> "getName".equals(method.getName())).count());
        return type.getClassLoader();
    }

    private static void assertOneTypeForThreadsAtOnce(Class<?> type) throws Exception {
        var threads = 8;
        var start = new CyclicBarrier(threads);
        Callable<JavaOpenClass> lookup = () -> {
            start.await();
            return JavaOpenClass.getOpenClass(type);
        };
        try (var executor = Executors.newFixedThreadPool(threads)) {
            for (var found : executor.invokeAll(Collections.nCopies(threads, lookup))) {
                // a lookup that failed throws here
                assertSame(JavaOpenClass.getOpenClass(type), found.get());
            }
        }
    }

    private static void awaitCollected(WeakReference<?> loader) {
        given().await().atMost(60, TimeUnit.SECONDS).until(() -> {
            System.gc();
            return loader.get() == null;
        });
    }

    /** A class to load again by a class loader of its own. */
    public static class Loaded {
        private String name;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }

    /** Defines {@link Loaded} once more, as a class of its own. */
    private static final class Loader extends ClassLoader {

        Loader() {
            this(JavaOpenClassCacheTest.class.getClassLoader());
        }

        private Loader(ClassLoader parent) {
            super(parent);
        }

        /** A class loader that neither the engine depends on nor depends on the engine. */
        static Loader apartFromEngine() {
            return new Loader(new ClassLoader(ClassLoader.getPlatformClassLoader()) {
            });
        }

        Class<?> load() throws IOException {
            var code = code();
            return defineClass(Loaded.class.getName(), code, 0, code.length);
        }

        static byte[] code() throws IOException {
            try (var bytes = JavaOpenClassCacheTest.class
                    .getResourceAsStream(JavaOpenClassCacheTest.class.getSimpleName() + "$Loaded.class")) {
                return bytes.readAllBytes();
            }
        }
    }
}
