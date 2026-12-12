package org.openl.binding.impl.cast;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.rules.annotations.CompiledValue;
import org.openl.types.java.MethodInvoker;

/**
 * Builds a value of a type marked with {@link CompiledValue} from a simpler one, with the {@code of} method the type
 * declares for it: a pattern from its text, or a matrix from an array.
 *
 * <p>A {@code null} gives a {@code null}. A value the type does not accept fails with the
 * {@link IllegalArgumentException} of the type, which tells the reason.
 *
 * @author Yury Molchan
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class CompiledValueCast implements IOpenCast {

    private static final String FACTORY_METHOD = "of";
    private static final String LENIENT_FACTORY_METHOD = "orNull";

    /** The most values built from texts that the cast keeps. */
    static final int KEPT_VALUES = 256;

    private final MethodInvoker factory;
    /** Builds the values when a call runs: it gives no value for an invalid argument when the type says so. */
    private final MethodInvoker runtimeFactory;
    /** The values built from texts when calls run. A compiled value is immutable, so every call can share it. */
    private final Map<String, Object> built = new ConcurrentHashMap<>();

    /**
     * The cast between the given types, or {@code null} when the target is no compiled value or declares no
     * {@code of} for exactly the source type.
     */
    static @Nullable CompiledValueCast of(Class<?> from, Class<?> to) {
        if (!to.isAnnotationPresent(CompiledValue.class)) {
            return null;
        }
        var factory = factoryOf(FACTORY_METHOD, from, to);
        var lenient = factoryOf(LENIENT_FACTORY_METHOD, from, to);
        if (factory == null) {
            return null;
        }
        return new CompiledValueCast(factory, lenient == null ? factory : lenient);
    }

    private static @Nullable MethodInvoker factoryOf(String name, Class<?> from, Class<?> to) {
        try {
            var factory = to.getMethod(name, from);
            return Modifier.isStatic(factory.getModifiers()) && factory.getReturnType() == to
                    ? new MethodInvoker(factory)
                    : null;
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    /**
     * Builds the value when a call runs. An invalid argument fails, or gives {@code null} when the type says so.
     *
     * <p>A value built from a text is kept and given again for the same text, so a pattern that comes from a
     * variable or a table cell is parsed once and not on every call.
     */
    @Override
    public @Nullable Object convert(@Nullable Object from) {
        if (!(from instanceof String text)) {
            return build(runtimeFactory, from);
        }
        var value = built.get(text);
        if (value == null) {
            value = build(runtimeFactory, text);
            if (value != null) {
                keep(text, value);
            }
        }
        return value;
    }

    /** Keeps the value of the text, one thread at a time, so the values never outnumber {@link #KEPT_VALUES}. */
    private void keep(String text, Object value) {
        synchronized (built) {
            if (built.size() >= KEPT_VALUES) {
                // Rules use few patterns. Texts that never repeat must not grow the memory
                built.clear();
            }
            built.put(text, value);
        }
    }

    /**
     * Builds the value of a constant, when the rules compile.
     *
     * @throws IllegalArgumentException when the type does not accept the constant, with the reason as its message
     */
    public @Nullable Object build(@Nullable Object from) {
        return build(factory, from);
    }

    private static @Nullable Object build(MethodInvoker factory, @Nullable Object from) {
        if (from == null) {
            return null;
        }
        try {
            return factory.invoke(null, new Object[]{from});
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof RuntimeException failure) {
                throw failure;
            }
            throw new IllegalStateException(e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public int getDistance() {
        return CastFactory.COMPILED_VALUE_CAST_DISTANCE;
    }

    @Override
    public boolean isImplicit() {
        return true;
    }
}
