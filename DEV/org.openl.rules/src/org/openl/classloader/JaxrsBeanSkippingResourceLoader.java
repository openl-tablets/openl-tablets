package org.openl.classloader;

import java.net.MalformedURLException;
import java.net.URL;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import groovy.lang.GroovyResourceLoader;

/**
 * Looks up Groovy sources, except for the JAX-RS request beans, which are generated at runtime and have none.
 *
 * <p>A class without a source is remembered: the name of a type of the rules is looked up as a class by every module
 * that uses it, and each time the whole classpath was searched. The names are forgotten when the classpath grows.
 */
class JaxrsBeanSkippingResourceLoader implements GroovyResourceLoader {
    private final GroovyResourceLoader delegate;

    /** The names of the classes no source was found for on the present classpath. */
    private final AtomicReference<Set<String>> absent = new AtomicReference<>(ConcurrentHashMap.newKeySet());

    JaxrsBeanSkippingResourceLoader(GroovyResourceLoader delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate cannot be null");
    }

    @Override
    public URL loadGroovySource(String filename) throws MalformedURLException {
        // A lookup that began before the classpath has grown writes its name into the set let go
        var known = absent.get();
        if (filename.startsWith("org.openl.jaxrs.") || known.contains(filename)) {
            return null;
        }
        var source = delegate.loadGroovySource(filename);
        if (source == null) {
            known.add(filename);
        }
        return source;
    }

    /** Makes the next lookup of every class search the classpath again. */
    void forgetAbsent() {
        absent.set(ConcurrentHashMap.newKeySet());
    }
}
