package org.openl.rules.cloner;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.UnaryOperator;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Cloners of the collections and the maps that have no cloner of their own, such as a {@code Vector}, an
 * {@code EnumSet}, a list of {@code Arrays.asList} or a view of a map.
 *
 * <p>A copy has the class of the source when the class can make one: by its public {@code clone()}, which keeps the
 * settings of the source such as its comparator, or else by its public constructor without arguments. Otherwise, as
 * for the views and the fixed-size lists of the JDK, a copy is a modifiable list, set or map, sorted as the source is.
 *
 * <p>The elements of a copy are the clones of the elements of the source, in the same order.
 *
 * @author Yury Molchan
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ContainerCloners {

    /**
     * Gives the cloner of a collection or a map.
     *
     * @return the cloner, or {@code null} for a class that is neither a collection nor a map
     */
    @SuppressWarnings("unchecked")
    static @Nullable ICloner<?> of(Class<?> clazz) {
        var isMap = Map.class.isAssignableFrom(clazz);
        if (!isMap && !Collection.class.isAssignableFrom(clazz)) {
            return null;
        }
        var sameClass = sameClass(clazz);
        if (isMap) {
            return MapCloner.<Map<Object, Object>, Map<Object, Object>>create(sameClass == null
                    ? ContainerCloners::newMap
                    : source -> (Map<Object, Object>) sameClass.apply(source));
        }
        return CollectionCloner.<Collection<Object>>create(sameClass == null
                ? ContainerCloners::newCollection
                : source -> (Collection<Object>) sameClass.apply(source));
    }

    /**
     * Makes an empty modifiable map for the entries of a map. It is sorted as the source is, and keeps the order of
     * the entries otherwise.
     */
    @SuppressWarnings("unchecked")
    public static Map<Object, Object> newMap(Map<?, ?> source) {
        return source instanceof SortedMap<?, ?> sorted
                ? new TreeMap<>((Comparator<Object>) sorted.comparator())
                : LinkedHashMap.newLinkedHashMap(source.size());
    }

    /**
     * Makes an empty modifiable collection for the elements of a collection: a set for a set, sorted as the source
     * is, and a list otherwise. It keeps the order of the elements.
     */
    @SuppressWarnings("unchecked")
    public static Collection<Object> newCollection(Collection<?> source) {
        return switch (source) {
            case SortedSet<?> sorted -> new TreeSet<>((Comparator<Object>) sorted.comparator());
            case Set<?> set -> LinkedHashSet.newLinkedHashSet(set.size());
            default -> new ArrayList<>(source.size());
        };
    }

    /**
     * Makes an empty container of the class of the source.
     *
     * @return the maker, or {@code null} when the class cannot make one
     */
    private static @Nullable UnaryOperator<Object> sameClass(Class<?> clazz) {
        var clone = publicClone(clazz);
        if (clone != null) {
            return source -> emptied(invoke(clone, source));
        }
        var constructor = publicConstructor(clazz);
        return constructor == null ? null : source -> newInstance(constructor);
    }

    /** The public {@code clone()} of a cloneable class, declared by the class or by a class it extends. */
    private static @Nullable Method publicClone(Class<?> clazz) {
        Method clone = null;
        if (Cloneable.class.isAssignableFrom(clazz)) {
            for (var type = clazz; type != null && clone == null; type = type.getSuperclass()) {
                clone = publicMethod(type);
            }
        }
        return clone;
    }

    private static @Nullable Method publicMethod(Class<?> type) {
        try {
            var method = type.getMethod("clone");
            return isAccessible(method.getDeclaringClass()) ? method : null;
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    private static @Nullable Constructor<?> publicConstructor(Class<?> clazz) {
        if (Modifier.isAbstract(clazz.getModifiers()) || !isAccessible(clazz)) {
            return null;
        }
        try {
            return clazz.getConstructor();
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    /** Whether any code may use the class: it and the classes it is nested in are public, in an exported package. */
    private static boolean isAccessible(Class<?> clazz) {
        try {
            MethodHandles.publicLookup().accessClass(clazz);
            return true;
        } catch (IllegalAccessException e) {
            return false;
        }
    }

    private static Object invoke(Method method, Object source) {
        try {
            return method.invoke(source);
        } catch (IllegalAccessException | InvocationTargetException e) {
            throw new IllegalStateException("Cannot copy " + source.getClass().getName() + ".", e);
        }
    }

    private static Object newInstance(Constructor<?> constructor) {
        try {
            return constructor.newInstance();
        } catch (InstantiationException | IllegalAccessException | InvocationTargetException e) {
            throw new IllegalStateException("Cannot create " + constructor.getDeclaringClass().getName() + ".", e);
        }
    }

    private static Object emptied(Object container) {
        if (container instanceof Map<?, ?> map) {
            map.clear();
        } else {
            ((Collection<?>) container).clear();
        }
        return container;
    }
}
