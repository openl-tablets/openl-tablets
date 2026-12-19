package org.openl.types.java;

import java.lang.ref.SoftReference;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import lombok.Synchronized;
import org.jspecify.annotations.Nullable;

import org.openl.classloader.OpenLClassLoader;

/**
 * Keeps the OpenL type of every Java class the engine has met, one type for a class.
 *
 * <p>Where a type is kept depends on how long its class lives, so that neither keeps the other in memory:
 * <ul>
 * <li>a type of a class of the engine, of a project or of a library a project brings is kept with its class, and is
 * let go together with the class loader of the class;</li>
 * <li>a type of a class the engine itself depends on, such as one of the JDK or of a library of the server, is kept
 * by the engine: kept with such a class, the type would keep the engine in memory after it is undeployed;</li>
 * <li>a type of a class of any other class loader, which may be closed before the engine or stay after it, is kept
 * softly: it is let go when the memory runs low, and built again by the next lookup.</li>
 * </ul>
 *
 * <p>A lookup of a known class of the first two kinds takes no lock, so any number of threads look types up at once.
 * The first lookup of a class registers it for {@link #resetClassloader(ClassLoader)} and may wait for a reset that
 * is running.
 *
 * <p>The types of the classes of a class loader that is closed are dropped by
 * {@link #resetClassloader(ClassLoader)}; a later lookup builds them again. A type that is being built while its
 * class loader is reset may stay, until the class loader is collected. The types of the classes the engine depends
 * on, the common Java classes among them, are never dropped.
 */
public final class JavaOpenClassCache {

    /** The class loaders the engine depends on: none of them is unloaded while the engine runs. */
    private static final Set<ClassLoader> ENGINE_PARENTS = engineParents();

    /**
     * The types of the classes that live no longer than the engine. A type is kept by its class, so it is collected
     * with it.
     */
    private final ClassValue<JavaOpenClass> types = new ClassValue<>() {
        @Override
        protected JavaOpenClass computeValue(Class<?> c) {
            resettable.add(c);
            return JavaOpenClass.newOpenClass(c);
        }
    };
    /**
     * The classes of {@link #types}, held weakly, to drop their types on a reset. The set is its own lock, for
     * adding a class and for going through the classes.
     */
    private final Set<Class<?>> resettable = Collections.synchronizedSet(
            Collections.newSetFromMap(new WeakHashMap<>()));
    /**
     * The types of the classes the engine depends on, the common ones included, kept as long as the engine runs.
     */
    private final Map<Class<?>, JavaOpenClass> engineTypes = new ConcurrentHashMap<>(commonTypes());
    /**
     * The types of the classes of the class loaders that live apart from the engine. Neither a class nor its type is
     * held strongly, so such a class loader is collected once it is closed and the memory runs low.
     */
    private final Map<Class<?>, SoftReference<JavaOpenClass>> foreignTypes = Collections.synchronizedMap(
            new WeakHashMap<>());

    public static JavaOpenClassCache getInstance() {
        return JavaOpenClassCacheHolder.INSTANCE;
    }

    /** The types of the common Java classes, which differ from the types built for any other class. */
    private static Map<Class<?>, JavaOpenClass> commonTypes() {
        var common = new HashMap<Class<?>, JavaOpenClass>();
        common.put(int.class, JavaOpenClass.INT);
        common.put(Integer.class, new JavaOpenClass(Integer.class, true));
        common.put(long.class, JavaOpenClass.LONG);
        common.put(Long.class, new JavaOpenClass(Long.class, true));
        common.put(double.class, JavaOpenClass.DOUBLE);
        common.put(Double.class, new JavaOpenClass(Double.class, true));
        common.put(float.class, JavaOpenClass.FLOAT);
        common.put(Float.class, new JavaOpenClass(Float.class, true));
        common.put(short.class, JavaOpenClass.SHORT);
        common.put(Short.class, new JavaOpenClass(Short.class, true));
        common.put(char.class, JavaOpenClass.CHAR);
        common.put(Character.class, new JavaOpenClass(Character.class, true));
        common.put(byte.class, JavaOpenClass.BYTE);
        common.put(Byte.class, new JavaOpenClass(Byte.class, true));
        common.put(boolean.class, JavaOpenClass.BOOLEAN);
        common.put(Boolean.class, new JavaOpenClass(Boolean.class, true));
        common.put(void.class, JavaOpenClass.VOID);
        common.put(Void.class, JavaOpenClass.CLS_VOID);
        common.put(String.class, JavaOpenClass.STRING);
        common.put(Object.class, JavaOpenClass.OBJECT);
        common.put(Class.class, JavaOpenClass.CLASS);
        common.put(Date.class, new JavaOpenClass(Date.class, true));
        common.put(BigInteger.class, new JavaOpenClass(BigInteger.class, true));
        common.put(BigDecimal.class, new JavaOpenClass(BigDecimal.class, true));
        common.put(Locale.class, new JavaOpenClass(Locale.class, true));
        return common;
    }

    JavaOpenClass get(Class<?> c) {
        var loader = c.getClassLoader();
        if (loader == null || ENGINE_PARENTS.contains(loader)) {
            var type = engineTypes.get(c);
            return type != null ? type : keepByEngine(c);
        }
        return JavaOpenInterface.mayOutliveEngine(c) ? keepSoftly(c) : types.get(c);
    }

    /**
     * Builds the type outside the map, as building it looks up other types, and keeps the first one built.
     */
    private JavaOpenClass keepByEngine(Class<?> c) {
        var built = JavaOpenClass.newOpenClass(c);
        var kept = engineTypes.putIfAbsent(c, built);
        return kept != null ? kept : built;
    }

    private JavaOpenClass keepSoftly(Class<?> c) {
        var kept = softType(c);
        if (kept != null) {
            return kept;
        }
        var built = JavaOpenClass.newOpenClass(c);
        synchronized (foreignTypes) {
            kept = softType(c);
            if (kept == null) {
                foreignTypes.put(c, new SoftReference<>(built));
            }
        }
        return kept != null ? kept : built;
    }

    private @Nullable JavaOpenClass softType(Class<?> c) {
        var reference = foreignTypes.get(c);
        return reference != null ? reference.get() : null;
    }

    /**
     * Drops the types of the classes that the given class loader has loaded, and of the classes of the class loaders
     * that an {@link OpenLClassLoader} bundles. A later lookup of such a class builds its type again.
     */
    @Synchronized("resettable")
    public void resetClassloader(ClassLoader cl) {
        // A class stays among the resettable ones: its type may be built again at any moment
        for (Class<?> c : resettable) {
            if (isLoadedBy(c, cl)) {
                types.remove(c);
            }
        }
        foreignTypes.keySet().removeIf(c -> isLoadedBy(c, cl));
    }

    private static boolean isLoadedBy(Class<?> c, ClassLoader cl) {
        var classLoader = c.getClassLoader();
        return classLoader == cl || cl instanceof OpenLClassLoader loader && loader.containsClassLoader(classLoader);
    }

    private static Set<ClassLoader> engineParents() {
        var parents = Collections.<ClassLoader>newSetFromMap(new IdentityHashMap<>());
        var engineLoader = JavaOpenClassCache.class.getClassLoader();
        for (var loader = engineLoader == null ? null : engineLoader.getParent(); loader != null; loader = loader
                .getParent()) {
            parents.add(loader);
        }
        return parents;
    }

    private static final class JavaOpenClassCacheHolder {
        private static final JavaOpenClassCache INSTANCE = new JavaOpenClassCache();
    }

}
