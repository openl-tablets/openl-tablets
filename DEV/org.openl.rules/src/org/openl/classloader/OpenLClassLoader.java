package org.openl.classloader;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

import groovy.lang.GroovyClassLoader;
import lombok.RequiredArgsConstructor;
import org.codehaus.groovy.control.CompilerConfiguration;
import org.jspecify.annotations.Nullable;

import org.openl.util.IOUtils;

/**
 * ClassLoader that have bundle classLoaders. When loading any class, at first tries to find it in bundle classLoaders
 * if can`t tries to find it in his parent.
 */
public class OpenLClassLoader extends GroovyClassLoader {

    /** Read by every class lookup, while a class loader may be added by another thread: copied on each addition. */
    private final Set<ClassLoader> bundleClassLoaders = new CopyOnWriteArraySet<>();

    /** Stands for the byte code of a class that is defined already, which the loader does not need any more. */
    private static final byte[] DEFINED = {};

    /** The byte code of the generated classes by their names; the byte code of a defined class is let go. */
    private final Map<String, byte[]> generatedClasses = new ConcurrentHashMap<>();

    private final Set<GroovyClassLoader> groovyClassLoaders = new CopyOnWriteArraySet<>();

    public OpenLClassLoader(ClassLoader parent) {
        this(new URL[0], parent);
    }

    private static CompilerConfiguration buildOpenLConfiguration() {
        CompilerConfiguration configuration = new CompilerConfiguration();
        configuration.addCompilationCustomizers(OpenLGroovyCompilerCustomizer.getInstance());
        return configuration;
    }

    public OpenLClassLoader(URL[] urls, ClassLoader parent) {
        super(parent, buildOpenLConfiguration(), true);
        if (urls != null && urls.length > 0) {
            for (URL url : urls) {
                addURL(url);
            }
            setResourceLoader(new JaxrsBeanSkippingResourceLoader(getResourceLoader()));
        } else {
            // Performance improvement, but groovy classes are loaded only from project classpath
            setResourceLoader(filename -> null);
        }
    }

    private static ClassLoader applyGroovySupport(ClassLoader classLoader) {
        if (classLoader instanceof GroovyClassLoader) {
            return classLoader;
        }
        GroovyClassLoader groovyClassLoader = new GroovyClassLoader(classLoader, buildOpenLConfiguration(), true);
        groovyClassLoader
                .setResourceLoader(new JaxrsBeanSkippingResourceLoader(groovyClassLoader.getResourceLoader()));
        return groovyClassLoader;
    }

    public void addClassLoader(ClassLoader classLoader) {
        Objects.requireNonNull(classLoader, "Bundle class loader cannot be null");

        if (classLoader == this) {
            throw new IllegalArgumentException("Bundle class loader cannot register himself");
        }

        if (classLoader instanceof OpenLClassLoader loader && loader.containsClassLoader(this)) {
            throw new IllegalArgumentException("Bundle class loader cannot register class loader containing himself");
        }
        ClassLoader classLoader1 = applyGroovySupport(classLoader);
        if (classLoader1 instanceof GroovyClassLoader loader && classLoader1 != classLoader) {
            groovyClassLoaders.add(loader);
        }
        bundleClassLoaders.add(classLoader1);
        // What was added may have the source of a class looked up before
        forgetAbsentSourcesOf(this);
    }

    @Override
    public void addURL(URL url) {
        super.addURL(url);
        // What was added may have the source of a class looked up before
        forgetAbsentSourcesOf(this);
    }

    /**
     * Makes the next lookup of a class without a source search the classpath again, here and in every class loader
     * visible from this one: a file written into a folder of the classpath may be the source.
     */
    public void forgetAbsentSources() {
        visibleFrom(this).forEach(OpenLClassLoader::forgetAbsentSourcesOf);
    }

    private static void forgetAbsentSourcesOf(ClassLoader loader) {
        if (loader instanceof GroovyClassLoader groovy
                && groovy.getResourceLoader() instanceof JaxrsBeanSkippingResourceLoader sources) {
            sources.forgetAbsent();
        }
    }

    public void addGeneratedClass(String name, byte[] byteCode) {
        if (generatedClasses.putIfAbsent(name, byteCode) != null) {
            throw new OpenLGeneratedClassAlreadyDefinedException(
                    "Byte code for class '%s' is already defined.".formatted(name));
        }

    }

    /** The class loader with its parents, and with the class loaders of the projects each of them depends on. */
    public static Set<ClassLoader> visibleFrom(ClassLoader loader) {
        var visible = new LinkedHashSet<ClassLoader>();
        collectVisible(loader, visible);
        return visible;
    }

    private static void collectVisible(ClassLoader loader, Set<ClassLoader> visible) {
        for (var next = loader; next != null && visible.add(next); next = next.getParent()) {
            if (next instanceof OpenLClassLoader own) {
                own.bundleClassLoaders.forEach(bundle -> collectVisible(bundle, visible));
            }
        }
    }

    /** Whether the class loader itself generates a class of the package, such as the bean of a Datatype. */
    public boolean generatesPackage(String packageName) {
        return generatedClasses.keySet()
                .stream()
                .anyMatch(name -> name.lastIndexOf('.') == packageName.length() && name.startsWith(packageName));
    }

    public boolean containsClassLoader(ClassLoader classLoader) {
        if (bundleClassLoaders.contains(classLoader)) {
            return true;
        }

        for (ClassLoader bundleClassLoader : bundleClassLoaders) {
            if (bundleClassLoader instanceof OpenLClassLoader loader && loader
                    .containsClassLoader(classLoader)) {
                return true;
            }
        }

        return false;
    }

    @Override
    public Class<?> loadClass(String name) throws ClassNotFoundException {
        Set<ClassLoader> c = Collections.newSetFromMap(new IdentityHashMap<>());
        c.add(this);
        return loadClass(name, c);
    }

    protected Class<?> loadClass(String name, Set<ClassLoader> c) throws ClassNotFoundException {
        try {
            return super.loadClass(name);
        } catch (ClassNotFoundException e) {
            byte[] byteCode = generatedClasses.get(name);
            if (byteCode != null) {
                return defineGeneratedClass(name, byteCode, e);
            }
            Class<?> clazz = findClassInBundles(name, c);
            if (clazz != null) {
                return clazz;
            }
            throw e;
        }
    }

    /**
     * Defines a previously generated class from its byte code. Reuses the class a concurrent call defined first
     * instead of defining it again.
     *
     * <p>A class loader may define a given name only once, so a second definition fails. The lookup and the definition
     * therefore run together under the class loading lock for the name.
     *
     * <p>When the byte code cannot be defined, the original {@code notFound} failure is reported, with the reason
     * the class is not defined attached to it.
     *
     * <p>Once the class is defined, the loader lets its byte code go.
     */
    private Class<?> defineGeneratedClass(String name, byte[] byteCode, ClassNotFoundException notFound)
            throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            var alreadyDefined = findLoadedClass(name);
            if (alreadyDefined != null) {
                return alreadyDefined;
            }
            try {
                var clazz = defineClass(name, byteCode, 0, byteCode.length);
                var packageName = clazz.getPackageName();
                if (getDefinedPackage(packageName) == null) {
                    definePackage(packageName, null, null, null, null, null, null, null);
                }
                // the loader finds the class from now on, so the byte code is kept by its generators only
                generatedClasses.put(name, DEFINED);
                return clazz;
            } catch (Exception e) {
                notFound.addSuppressed(e);
                throw notFound;
            }
        }
    }

    private Class<?> findClassInBundles(String name, Set<ClassLoader> c) {
        for (ClassLoader bundleClassLoader : bundleClassLoaders) {
            if (c.contains(bundleClassLoader)) {
                continue;
            }
            c.add(bundleClassLoader);
            var clazz = findClassInBundle(bundleClassLoader, name, c);
            if (clazz != null) {
                return clazz;
            }
        }

        return null;
    }

    private @Nullable Class<?> findClassInBundle(ClassLoader bundleClassLoader, String name, Set<ClassLoader> c) {
        try {
            // if current class loader contains appropriate class - it will
            // be returned as a result
            //
            return switch (bundleClassLoader) {
                case OpenLClassLoader sbc when sbc.getParent() == this -> {
                    var clazz = sbc.findLoadedClass(name);
                    yield clazz != null ? clazz : sbc.findClassInBundles(name, c);
                }
                case OpenLClassLoader loader -> loader.loadClass(name, c);
                default -> bundleClassLoader.loadClass(name);
            };
        } catch (ClassNotFoundException ignored) {
            // Not in this bundle; the next bundle is searched.
            return null;
        }
    }

    private URL findResourceInBundles(String name, Set<ClassLoader> c) {
        for (ClassLoader bundleClassLoader : bundleClassLoaders) {
            if (c.contains(bundleClassLoader)) {
                continue;
            }
            c.add(bundleClassLoader);
            var url = switch (bundleClassLoader) {
                case OpenLClassLoader sbcl when sbcl.getParent() == this -> sbcl.findResourceInBundles(name, c);
                case OpenLClassLoader sbcl -> sbcl.getResource(name, c);
                default -> bundleClassLoader.getResource(name);
            };
            if (url != null) {
                return url;
            }
        }
        return null;
    }

    private InputStream findResourceAsStreamInBundles(String name, Set<ClassLoader> c) {
        for (ClassLoader bundleClassLoader : bundleClassLoaders) {
            if (c.contains(bundleClassLoader)) {
                continue;
            }
            c.add(bundleClassLoader);
            var inputStream = switch (bundleClassLoader) {
                case OpenLClassLoader sbcl when sbcl.getParent() == this -> sbcl.findResourceAsStreamInBundles(name, c);
                case OpenLClassLoader sbcl -> sbcl.getResourceAsStream(name, c);
                default -> bundleClassLoader.getResourceAsStream(name);
            };
            if (inputStream != null) {
                return inputStream;
            }
        }
        return null;
    }

    private void findResourcesInBundles(String name,
                                        Set<ClassLoader> c,
                                        List<Enumeration<URL>> queue) throws IOException {
        for (ClassLoader bundleClassLoader : bundleClassLoaders) {
            if (c.contains(bundleClassLoader)) {
                continue;
            }
            c.add(bundleClassLoader);
            switch (bundleClassLoader) {
                case OpenLClassLoader sbcl when sbcl.getParent() == this -> sbcl.findResourcesInBundles(name, c, queue);
                case OpenLClassLoader sbcl -> queue.add(sbcl.getResources(name, c));
                default -> queue.add(bundleClassLoader.getResources(name));
            }
        }
    }

    private Enumeration<URL> getResources(String name, Set<ClassLoader> c) throws IOException {
        LinkedList<Enumeration<URL>> resources = new LinkedList<>();
        resources.add(super.getResources(name));
        findResourcesInBundles(name, c, resources);
        return new CompoundEnumeration(resources);
    }

    @Override
    public Enumeration<URL> getResources(String name) throws IOException {
        Set<ClassLoader> c = Collections.newSetFromMap(new IdentityHashMap<>());
        c.add(this);
        return getResources(name, c);
    }

    private URL getResource(String name, Set<ClassLoader> c) {
        URL url = super.getResource(name);
        if (url != null) {
            return url;
        }
        return findResourceInBundles(name, c);
    }

    @Override
    public URL getResource(String name) {
        Set<ClassLoader> c = Collections.newSetFromMap(new IdentityHashMap<>());
        c.add(this);
        return getResource(name, c);
    }

    private InputStream getResourceAsStream(String name, Set<ClassLoader> c) {
        InputStream inputStream = super.getResourceAsStream(name);
        if (inputStream != null) {
            return inputStream;
        }
        return findResourceAsStreamInBundles(name, c);
    }

    @Override
    public InputStream getResourceAsStream(String name) {
        Set<ClassLoader> c = Collections.newSetFromMap(new IdentityHashMap<>());
        c.add(this);
        return getResourceAsStream(name, c);
    }

    private void addURLToList(List<URL> urls, URL url) {
        for (URL existingURL : urls) {
            if (existingURL.sameFile(url)) {
                return;
            }
        }
        urls.add(url);
    }

    private void addURLsFromBundles(Set<ClassLoader> c, List<URL> urls) {
        for (ClassLoader bundleClassLoader : bundleClassLoaders) {
            if (c.contains(bundleClassLoader)) {
                continue;
            }
            c.add(bundleClassLoader);
            if (bundleClassLoader instanceof OpenLClassLoader sbcl && bundleClassLoader.getParent() == this) {
                sbcl.addURLsFromBundles(c, urls);
            } else if (bundleClassLoader instanceof OpenLClassLoader sbcl) {
                for (URL url : sbcl.getURLs(c)) {
                    addURLToList(urls, url);
                }
            } else if (bundleClassLoader instanceof URLClassLoader loader) {
                for (URL url : loader.getURLs()) {
                    addURLToList(urls, url);
                }
            }
        }
    }

    private URL[] getURLs(Set<ClassLoader> c) {
        List<URL> urls = new ArrayList<>();
        for (URL url : super.getURLs()) {
            addURLToList(urls, url);
        }
        addURLsFromBundles(c, urls);
        return urls.toArray(new URL[0]);
    }

    @Override
    public URL[] getURLs() {
        Set<ClassLoader> c = Collections.newSetFromMap(new IdentityHashMap<>());
        c.add(this);
        return getURLs(c);
    }

    @Override
    public void close() throws IOException {
        try {
            super.close();
        } finally {
            groovyClassLoaders.forEach(IOUtils::closeQuietly);
        }
    }

    /*
     * A utility class that will enumerate over an enumerations queue.
     */
    // ClassLoader.getResources() returns an Enumeration, so the combined result must be one.
    @SuppressWarnings("java:S1150")
    @RequiredArgsConstructor
    private static final class CompoundEnumeration implements Enumeration<URL> {
        private final Queue<Enumeration<URL>> queue;
        private Enumeration<URL> cursor;

        private boolean next() {
            if (cursor != null && cursor.hasMoreElements()) {
                return true;
            }
            while (!queue.isEmpty()) {
                cursor = queue.poll();
                if (cursor != null && cursor.hasMoreElements()) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean hasMoreElements() {
            return next();
        }

        @Override
        public URL nextElement() {
            if (!next()) {
                throw new NoSuchElementException();
            }
            return cursor.nextElement();
        }
    }
}
