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
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.reflect.ConstructorUtils;
import org.apache.commons.lang3.reflect.MethodUtils;

import org.openl.rules.helpers.IntRange;
import org.openl.util.RuntimeExceptionWrapper;

/**
 * Gives convertors from one class to another.
 *
 * @author PUdalau
 */
public class ObjectToDataConvertorFactory {

    private ObjectToDataConvertorFactory() {
        // Utility class
    }

    @RequiredArgsConstructor
    public static class ClassCastPair {
        private final Class<?> from;
        private final Class<?> to;

        @Override
        public int hashCode() {
            return to.hashCode() + from.hashCode();
        }

        @Override
        public boolean equals(Object obj) {
            if (!(obj instanceof ClassCastPair pair)) {
                return false;
            }
            return from == pair.from && to == pair.to;
        }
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

    private static final Map<ClassCastPair, IObjectToDataConvertor> converters = new ConcurrentHashMap<>();

    static {
        converters.put(new ClassCastPair(Integer.class, IntRange.class), e -> new IntRange((Integer) e));

        converters.put(new ClassCastPair(int.class, IntRange.class), e -> new IntRange((Integer) e));

        converters.put(new ClassCastPair(Double.class, double.class), COPY);
        converters.put(new ClassCastPair(double.class, Double.class), COPY);
        converters.put(new ClassCastPair(int.class, Integer.class), COPY);
        converters.put(new ClassCastPair(Integer.class, int.class), COPY);
        converters.put(new ClassCastPair(Long.class, long.class), COPY);
        converters.put(new ClassCastPair(Long.class, BigInteger.class), e -> BigInteger.valueOf((Long) e));

        converters.put(new ClassCastPair(Date.class, Calendar.class), e -> {
            Calendar cal = Calendar.getInstance(LocaleDependConvertor.getLocale());
            cal.setTime((Date) e);
            return cal;
        });

        converters.put(new ClassCastPair(Date.class, LocalDate.class), e -> Instant.ofEpochMilli(((Date) e).getTime())
                .atZone(ZoneId.systemDefault())
                .toLocalDate());

        converters.put(new ClassCastPair(Date.class, ZonedDateTime.class), e -> ZonedDateTime.ofInstant(Instant.ofEpochMilli(((Date) e).getTime()),
                ZoneId.systemDefault()));

        converters.put(new ClassCastPair(Date.class, Instant.class), e -> ((Date) e).toInstant());

        converters.put(new ClassCastPair(Date.class, LocalTime.class), e -> Instant.ofEpochMilli(((Date) e).getTime())
                .atZone(ZoneId.systemDefault())
                .toLocalTime());

        converters.put(new ClassCastPair(Date.class, LocalDateTime.class), e -> Instant.ofEpochMilli(((Date) e).getTime())
                .atZone(ZoneId.systemDefault())
                .toLocalDateTime());

    }

    public static final IObjectToDataConvertor NO_Convertor = e -> new UnsupportedOperationException();

    /**
     * @return NO_Convertor if value is not convertable to expected type.
     */
    public static IObjectToDataConvertor getConvertor(Class<?> toClass, Class<?> fromClass) {
        if (toClass == fromClass) {
            return COPY;
        }
        var pair = new ClassCastPair(fromClass, toClass);

        var convertor = converters.get(pair);
        if (convertor != null) {
            return convertor;
        }

        Method method = getValueOfMethod(toClass, fromClass);
        if (method != null) {
            convertor = new StaticMethodConvertor(method);
        } else {
            // try to find appropriate constructor.
            //
            var ctr = ConstructorUtils.getMatchingAccessibleConstructor(toClass, fromClass);

            if (ctr != null) {
                convertor = new MatchedConstructorConvertor(ctr);
            } else {
                convertor = NO_Convertor;
            }
        }
        converters.put(pair, convertor);
        return convertor;
    }

    private static Method getValueOfMethod(Class<?> toClass, Class<?> fromClass) {
        if (fromClass == null) {
            return null;
        }
        Method method = MethodUtils.getAccessibleMethod(toClass, "valueOf", fromClass);
        return method == null ? MethodUtils.getAccessibleMethod(toClass, "valueOf", Object.class) : method;
    }

}
