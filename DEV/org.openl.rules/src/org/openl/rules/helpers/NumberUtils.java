package org.openl.rules.helpers;

import java.math.BigDecimal;
import java.math.BigInteger;

public final class NumberUtils {

    private NumberUtils() {
    }

    public static boolean isObjectFloatPointNumber(Object value) {
        if (value != null) {
            return isFloatPointType(value.getClass());
        }
        return false;
    }

    public static boolean isFloatPointType(Class<?> cls) {
        return cls != null && (float.class == cls || double.class == cls || Float.class == cls || Double.class == cls
                || BigDecimal.class.isAssignableFrom(cls));
    }

    public static boolean isNonFloatPointType(Class<?> cls) {
        return cls != null && (byte.class == cls || short.class == cls || int.class == cls || long.class == cls
                || Byte.class == cls || Short.class == cls || Integer.class == cls || Long.class == cls || BigInteger.class == cls);
    }

    public static Double convertToDouble(Object object) {
        return switch (object) {
            case Float value -> Double.parseDouble(value.toString());
            case Double value -> value;
            case BigDecimal value -> value.doubleValue();
            case Byte value -> value.doubleValue();
            case Short value -> value.doubleValue();
            case Integer value -> value.doubleValue();
            case Long value -> value.doubleValue();
            case BigInteger value -> value.doubleValue();
            case null, default -> null;
        };
    }

    /**
     * Gets the scale of the income value. Note that if the value will be of type {@link Float},
     * the scale will be defined via value.doubleValue() method call. And the scale will differ from the income.
     *
     * @param value
     * @return number of values after the comma
     * @throws {@link NullPointerException} if the income is <code>null</code>
     */
    public static int getScale(Number value) {
        if (value == null) {
            throw new NullPointerException("Null value is not supported");
        }

        if (value instanceof BigDecimal decimal) {
            /**
             * If BigDecimal the scale can be taken directly
             */
            return decimal.scale();
        }

        if (isObjectFloatPointNumber(value)) {
            /**
             * Process as float point value
             */
            return getScale(convertToDouble(value).doubleValue());
        } else {
            /**
             * Process as integer value
             */
            return BigDecimal.valueOf(value.longValue()).scale();
        }
    }

    public static int getScale(double value) {
        if (!Double.isNaN(value) && !Double.isInfinite(value)) {
            BigDecimal decimal = BigDecimal.valueOf(value);

            return decimal.scale();
        }
        return 0;
    }

    public static int getScale(float value) {
        return getScale(Double.parseDouble(Float.toString(value)));
    }

    public static boolean isNumberType(Class<?> cls) {
        return isFloatPointType(cls) || isNonFloatPointType(cls);
    }

}
