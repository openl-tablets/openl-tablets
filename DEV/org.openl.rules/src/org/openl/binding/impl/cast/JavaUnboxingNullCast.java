package org.openl.binding.impl.cast;

import java.util.Map;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import org.openl.types.IOpenClass;
import org.openl.types.java.JavaOpenClass;

@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public class JavaUnboxingNullCast implements IOpenCast {

    private static final Map<Class<?>, JavaUnboxingNullCast> FACTORY = Map.of(
            void.class, new JavaUnboxingNullCast(JavaOpenClass.getOpenClass(void.class)),
            boolean.class, new JavaUnboxingNullCast(JavaOpenClass.getOpenClass(boolean.class)),
            byte.class, new JavaUnboxingNullCast(JavaOpenClass.getOpenClass(byte.class)),
            short.class, new JavaUnboxingNullCast(JavaOpenClass.getOpenClass(short.class)),
            char.class, new JavaUnboxingNullCast(JavaOpenClass.getOpenClass(char.class)),
            int.class, new JavaUnboxingNullCast(JavaOpenClass.getOpenClass(int.class)),
            long.class, new JavaUnboxingNullCast(JavaOpenClass.getOpenClass(long.class)),
            float.class, new JavaUnboxingNullCast(JavaOpenClass.getOpenClass(float.class)),
            double.class, new JavaUnboxingNullCast(JavaOpenClass.getOpenClass(double.class)));

    private final IOpenClass primitiveOpenType;

    static JavaUnboxingNullCast getInstance(Class<?> toClass) {
        return FACTORY.get(toClass);
    }

    @Override
    public Object convert(Object from) {
        return primitiveOpenType.nullObject();
    }

    @Override
    public int getDistance() {
        return CastFactory.JAVA_UNBOXING_CAST_DISTANCE;
    }

    @Override
    public boolean isImplicit() {
        return true;
    }
}
