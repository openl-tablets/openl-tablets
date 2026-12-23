package org.openl.binding.impl.cast;

import java.lang.reflect.Array;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.types.IOpenClass;
import org.openl.util.ArrayElements;
import org.openl.util.OpenClassUtils;
import org.openl.vm.IRuntimeEnv;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class ArrayCast implements IOpenCast {

    private final IOpenClass toComponentType;
    private final IOpenCast openCast;

    @Override
    public @Nullable Object convert(Object from) {
        return convert(from, null);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Each element is converted during the same execution.
     */
    @Override
    public @Nullable Object convert(Object from, @Nullable IRuntimeEnv env) {
        if (from == null) {
            return null;
        }
        Class<?> fromClass = from.getClass();
        var toClass = OpenClassUtils.requireInstanceClass(toComponentType);
        if (!fromClass.isArray()) {
            throw new ClassCastException(
                    "Cannot cast '%s' to '%s'.".formatted(fromClass.getTypeName(), toClass.getTypeName()));
        }
        var length = Array.getLength(from);
        Object convertedArray = Array.newInstance(toClass, length);
        if (openCast instanceof JavaDownCast && toClass.isAssignableFrom(fromClass.getComponentType())) {
            // A down cast keeps an element of the target type as it is, so the array is copied in one move
            System.arraycopy(from, 0, convertedArray, 0, length);
            return convertedArray;
        }
        for (var i = 0; i < length; i++) {
            Object fromValue = ArrayElements.get(from, i);
            var toValue = openCast.convert(fromValue, env);
            ArrayElements.set(convertedArray, i, toValue);
        }
        return convertedArray;
    }

    @Override
    public int getDistance() {
        return openCast.getDistance();
    }

    @Override
    public boolean isImplicit() {
        return openCast.isImplicit();
    }

}
