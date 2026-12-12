package org.openl.binding.impl.cast;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.rules.annotations.CompiledValue;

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

    private final Method factory;
    /** Builds the values when a call runs, when the type gives no value for an invalid argument instead of failing. */
    private final @Nullable Method lenientFactory;

    /**
     * The cast between the given types, or {@code null} when the target is no compiled value or declares no
     * {@code of} for exactly the source type.
     */
    static @Nullable CompiledValueCast of(Class<?> from, Class<?> to) {
        if (!to.isAnnotationPresent(CompiledValue.class)) {
            return null;
        }
        var factory = factoryOf(FACTORY_METHOD, from, to);
        return factory == null ? null : new CompiledValueCast(factory, factoryOf(LENIENT_FACTORY_METHOD, from, to));
    }

    private static @Nullable Method factoryOf(String name, Class<?> from, Class<?> to) {
        try {
            var factory = to.getMethod(name, from);
            return Modifier.isStatic(factory.getModifiers()) && factory.getReturnType() == to ? factory : null;
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    /**
     * Builds the value when a call runs. An invalid argument fails, or gives {@code null} when the type says so.
     */
    @Override
    public @Nullable Object convert(@Nullable Object from) {
        return build(lenientFactory == null ? factory : lenientFactory, from);
    }

    /**
     * Builds the value of a constant, when the rules compile.
     *
     * @throws IllegalArgumentException when the type does not accept the constant, with the reason as its message
     */
    public @Nullable Object build(@Nullable Object from) {
        return build(factory, from);
    }

    private static @Nullable Object build(Method factory, @Nullable Object from) {
        if (from == null) {
            return null;
        }
        try {
            return factory.invoke(null, from);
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
