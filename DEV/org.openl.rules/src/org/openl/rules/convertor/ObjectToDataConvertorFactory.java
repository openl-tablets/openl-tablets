package org.openl.rules.convertor;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.math.BigInteger;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.reflect.ConstructorUtils;
import org.apache.commons.lang3.reflect.MethodUtils;
import org.jspecify.annotations.Nullable;

import org.openl.rules.helpers.IntRange;
import org.openl.util.RuntimeExceptionWrapper;

/**
 * Gives convertors from one class to another.
 *
 * @author PUdalau
 */
public final class ObjectToDataConvertorFactory {

    private ObjectToDataConvertorFactory() {
        // Utility class
    }

    public record ClassCastPair(Class<?> from, Class<?> to) {
    }

    @RequiredArgsConstructor
    public static class MatchedConstructorConvertor implements IObjectToDataConvertor {
        private final Constructor<?> ctr;

        @Override
        public Object convert(Object data) {
            try {
                return ctr.newInstance(data);
            } catch (Exception e) {
                throw RuntimeExceptionWrapper.wrap(e);
            }
        }
    }

    /**
     * Contains static method as a private field for constructing new objects of appropriate type.
     *
     * @author DLiauchuk
     */
    public static class StaticMethodConvertor implements IObjectToDataConvertor {
        private final Method staticMethod;

        public StaticMethodConvertor(Method staticMethod) {
            if (!Modifier.isStatic(staticMethod.getModifiers())) {
                throw new IllegalArgumentException("Income method should be static");
            }
            this.staticMethod = staticMethod;
        }

        @Override
        public Object convert(Object data) {
            try {
                // first argument is null as field staticMethod represents only
                // static method.
                //
                return staticMethod.invoke(null, data);
            } catch (Exception e) {
                throw RuntimeExceptionWrapper.wrap(e);
            }
        }
    }

    private static final IObjectToDataConvertor COPY = data -> data;

    /** The convertors between the classes of the JDK and the engine, which are never unregistered. */
    private static final Map<ClassCastPair, IObjectToDataConvertor> common = new HashMap<>();

    /** The convertors found by reflection, which may refer to the classes of a project. */
    private static final Map<ClassCastPair, IObjectToDataConvertor> converters = new ConcurrentHashMap<>();

    static {
        common.put(new ClassCastPair(Integer.class, IntRange.class), e -> new IntRange((Integer) e));

        common.put(new ClassCastPair(int.class, IntRange.class), e -> new IntRange((Integer) e));

        common.put(new ClassCastPair(Double.class, double.class), COPY);
        common.put(new ClassCastPair(double.class, Double.class), COPY);
        common.put(new ClassCastPair(int.class, Integer.class), COPY);
        common.put(new ClassCastPair(Integer.class, int.class), COPY);
        common.put(new ClassCastPair(Long.class, long.class), COPY);
        common.put(new ClassCastPair(Long.class, BigInteger.class), e -> BigInteger.valueOf((Long) e));

        common.put(new ClassCastPair(Date.class, Calendar.class), e -> {
            Calendar cal = Calendar.getInstance(LocaleDependConvertor.getLocale());
            cal.setTime((Date) e);
            return cal;
        });

        common.put(new ClassCastPair(Date.class, LocalDate.class), e -> Instant.ofEpochMilli(((Date) e).getTime())
                .atZone(ZoneId.systemDefault())
                .toLocalDate());

        common.put(new ClassCastPair(Date.class, ZonedDateTime.class), e -> ZonedDateTime.ofInstant(Instant.ofEpochMilli(((Date) e).getTime()),
                ZoneId.systemDefault()));

        common.put(new ClassCastPair(Date.class, Instant.class), e -> ((Date) e).toInstant());

        common.put(new ClassCastPair(Date.class, LocalTime.class), e -> Instant.ofEpochMilli(((Date) e).getTime())
                .atZone(ZoneId.systemDefault())
                .toLocalTime());

        common.put(new ClassCastPair(Date.class, LocalDateTime.class), e -> Instant.ofEpochMilli(((Date) e).getTime())
                .atZone(ZoneId.systemDefault())
                .toLocalDateTime());

    }

    public static final IObjectToDataConvertor NO_Convertor = e -> {
        throw new UnsupportedOperationException();
    };

    /**
     * @return NO_Convertor if value is not convertable to expected type.
     */
    public static IObjectToDataConvertor getConvertor(Class<?> toClass, Class<?> fromClass) {
        if (toClass == fromClass) {
            return COPY;
        }
        var pair = new ClassCastPair(fromClass, toClass);
        var convertor = common.get(pair);
        return convertor != null ? convertor : converters.computeIfAbsent(pair, p -> findConvertor(toClass, fromClass));
    }

    private static IObjectToDataConvertor findConvertor(Class<?> toClass, Class<?> fromClass) {
        var method = getValueOfMethod(toClass, fromClass);
        if (method != null) {
            return new StaticMethodConvertor(method);
        }
        // try to find appropriate constructor.
        var ctr = ConstructorUtils.getMatchingAccessibleConstructor(toClass, fromClass);
        return ctr != null ? new MatchedConstructorConvertor(ctr) : NO_Convertor;
    }

    /**
     * Forgets the convertors from or to the classes of the class loader, so that the class loader can be unloaded.
     *
     * @param classLoader the class loader to unregister
     */
    public static void unregisterClassLoader(ClassLoader classLoader) {
        converters.keySet()
                .removeIf(pair -> isLoadedBy(pair.from(), classLoader) || isLoadedBy(pair.to(), classLoader));
    }

    private static boolean isLoadedBy(@Nullable Class<?> clazz, ClassLoader classLoader) {
        return clazz != null && String2DataConvertorFactory.isLoadedBy(clazz.getClassLoader(), classLoader);
    }

    private static Method getValueOfMethod(Class<?> toClass, Class<?> fromClass) {
        if (fromClass == null) {
            return null;
        }
        Method method = MethodUtils.getAccessibleMethod(toClass, "valueOf", fromClass);
        return method == null ? MethodUtils.getAccessibleMethod(toClass, "valueOf", Object.class) : method;
    }

}
