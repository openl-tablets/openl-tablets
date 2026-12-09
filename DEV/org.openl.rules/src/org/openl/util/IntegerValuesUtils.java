package org.openl.util;

import java.math.BigInteger;

public final class IntegerValuesUtils {

    private IntegerValuesUtils() {
    }

    public static boolean isIntegerValue(Class<?> clazz) {
        return byte.class == clazz || short.class == clazz || int.class == clazz || long.class == clazz || Byte.class == clazz || Short.class == clazz || Integer.class == clazz || Long.class == clazz || BigInteger.class == clazz;
    }

    public static Object createNewObjectByType(Class<?> clazz, String value) {
        var type = ClassUtils.primitiveToWrapper(clazz);
        if (Byte.class == type) {
            return Byte.valueOf(value);
        } else if (Short.class == type) {
            return Short.valueOf(value);
        } else if (Integer.class == type) {
            return Integer.valueOf(value);
        } else if (Long.class == type) {
            return Long.valueOf(value);
        } else if (BigInteger.class == type) {
            return new BigInteger(value);
        }

        return null;
    }
}
