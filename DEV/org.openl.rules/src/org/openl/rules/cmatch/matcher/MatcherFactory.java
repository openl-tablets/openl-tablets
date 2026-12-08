package org.openl.rules.cmatch.matcher;

import java.util.Map;

import org.openl.rules.helpers.DoubleRange;
import org.openl.rules.helpers.IntRange;
import org.openl.types.IOpenClass;
import org.openl.util.ClassUtils;

public final class MatcherFactory {

    private static final NumberMatchMatcher INTEGER = new NumberMatchMatcher(Integer.class, IntRange.class);
    private static final NumberMatchMatcher DOUBLE = new NumberMatchMatcher(Double.class, DoubleRange.class);
    private static final NumberMatchMatcher LONG = new NumberMatchMatcher(Long.class, IntRange.class);
    private static final NumberMatchMatcher FLOAT = new NumberMatchMatcher(Float.class, DoubleRange.class);
    private static final Map<Class<?>, IMatcher> NUMBER_MATCHERS = Map.of(Integer.class,
            INTEGER,
            int.class,
            INTEGER,
            Double.class,
            DOUBLE,
            double.class,
            DOUBLE,
            Long.class,
            LONG,
            long.class,
            LONG,
            Float.class,
            FLOAT,
            float.class,
            FLOAT);

    private MatcherFactory() {
    }

    /**
     * Returns the matcher of the operation for the values of the given type.
     *
     * <ul>
     * <li>{@code match} — both are equal, or the actual value is in the range;</li>
     * <li>{@code min} — the variable is bigger than or equal to the check value;</li>
     * <li>{@code max} — the variable is less than or equal to the check value.</li>
     * </ul>
     *
     * @return {@code null} when the operation is unknown or does not support the type
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static IMatcher getMatcher(String operationName, IOpenClass type) {
        Class<?> c = type.getInstanceClass();
        return switch (operationName) {
            case "match" -> {
                if (c != null && c.isEnum()) {
                    yield new EnumMatchMatcher(c);
                }
                var matcher = c == null ? null : NUMBER_MATCHERS.get(c);
                yield matcher != null || !isComparable(c) ? matcher : new ClassMatchMatcher(c);
            }
            case "min", "max" -> isComparable(c) ? new ClassMinMaxMatcher(c, "max".equals(operationName)) : null;
            case null, default -> null;
        };
    }

    private static boolean isComparable(Class<?> c) {
        return ClassUtils.isAssignable(c, Comparable.class);
    }
}
