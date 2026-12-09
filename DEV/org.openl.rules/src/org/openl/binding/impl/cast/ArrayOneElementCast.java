package org.openl.binding.impl.cast;

import java.lang.reflect.Array;
import java.util.Objects;

import lombok.Getter;
import org.jspecify.annotations.Nullable;

import org.openl.types.IOpenClass;
import org.openl.util.ArrayElements;
import org.openl.vm.IRuntimeEnv;

final class ArrayOneElementCast implements IArrayOneElementCast, IOpenCast {

    private final IOpenClass to;
    private final IOpenCast openCast;
    @Getter
    private final int distance;

    ArrayOneElementCast(IOpenClass to, IOpenCast openCast) {
        this.to = Objects.requireNonNull(to, "to cannot be null");
        this.openCast = openCast;
        this.distance = CastFactory.ARRAY_ONE_ELEMENT_CAST_DISTANCE + openCast.getDistance();
    }

    @Override
    public @Nullable Object convert(Object from) {
        return convert(from, null);
    }

    @Override
    public @Nullable Object convert(Object from, @Nullable IRuntimeEnv env) {
        if (from == null) {
            return null;
        }

        if (from.getClass().isArray()) {
            if (Array.getLength(from) == 1) {
                return openCast.convert(ArrayElements.get(from, 0), env);
            }
            throw new ClassCastException("""
                    Cannot convert '%s' to '%s'. \
                    The number of elements in the array is '%s' instead of only one element that is expected.""".formatted(
                    from.getClass().getTypeName(),
                    to.getName(),
                    Array.getLength(from)));
        }
        throw new ClassCastException(
                "Cannot convert from '%s' to '%s'.".formatted(from.getClass().getTypeName(), to.getName()));
    }

    @Override
    public boolean isImplicit() {
        return false;
    }
}
