package org.openl.rules.serialization;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * The mix-in classes generated in a class loader, to reuse for every object mapper made for it.
 *
 * <p>A generated class stays in its class loader as long as the class loader lives, and its name is unique. Without
 * the reuse, a class loader gets one more class for every type each time an object mapper is made for it.
 *
 * <p>A mix-in class is found by a key that names everything it is generated from, by names only. Neither the key nor
 * the reuse keep the class loader or its classes alive: a class may still be collected, and is generated again then.
 *
 * @author Yury Molchan
 */
final class GeneratedMixIns {

    private static final Map<ClassLoader, Map<Object, WeakReference<Class<?>>>> BY_CLASS_LOADER =
            Collections.synchronizedMap(new WeakHashMap<>());

    private GeneratedMixIns() {
    }

    /**
     * The mix-in class generated for the key in the class loader, or the one the generator generates now.
     *
     * @param classLoader the class loader the class is generated in
     * @param key         what the class is generated from, by names only, with {@code equals} and {@code hashCode}
     * @param generator   generates the class in the class loader
     */
    static Class<?> get(ClassLoader classLoader, Object key, Supplier<Class<?>> generator) {
        var classes = BY_CLASS_LOADER.computeIfAbsent(classLoader, loader -> new ConcurrentHashMap<>());
        var generated = classes.get(key);
        var mixIn = generated == null ? null : generated.get();
        if (mixIn == null) {
            mixIn = generator.get();
            classes.put(key, new WeakReference<>(mixIn));
        }
        return mixIn;
    }
}
