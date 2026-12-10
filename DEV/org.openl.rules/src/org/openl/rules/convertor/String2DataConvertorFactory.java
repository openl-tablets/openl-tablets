/*
 * Created on Nov 3, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.rules.convertor;

import java.io.Serializable;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Function;

import org.openl.binding.IBindingContext;
import org.openl.classloader.OpenLClassLoader;
import org.openl.rules.helpers.CharRange;
import org.openl.rules.helpers.DoubleRange;
import org.openl.rules.helpers.IntRange;
import org.openl.rules.helpers.StringRange;
import org.openl.types.IOpenClass;

/**
 * @author snshor
 */
public final class String2DataConvertorFactory {

    private String2DataConvertorFactory() {
        // Utility class
    }

    /**
     * Strong reference to common converters
     */
    private static final HashMap<Class<?>, IString2DataConvertor<?>> convertors;

    @SuppressWarnings("rawtypes")
    private static final Map<Class<?>, IString2DataConvertor> convertorsCache = new WeakHashMap<>();

    static {
        convertors = new HashMap<>();
        convertors.put(Object.class, new String2StringConvertor());
        convertors.put(Serializable.class, new String2StringConvertor());
        convertors.put(Comparable.class, new String2StringConvertor());
        convertors.put(int.class, String2IntegersConvertor.INT);
        convertors.put(double.class, new String2DoubleConvertor());
        convertors.put(char.class, new String2CharConvertor());
        convertors.put(boolean.class, new String2BooleanConvertor());
        convertors.put(long.class, String2IntegersConvertor.LONG);
        convertors.put(byte.class, String2IntegersConvertor.BYTE);
        convertors.put(short.class, String2IntegersConvertor.SHORT);
        convertors.put(float.class, new String2FloatConvertor());

        convertors.put(Integer.class, String2IntegersConvertor.INT);
        convertors.put(Byte.class, String2IntegersConvertor.BYTE);
        convertors.put(Short.class, String2IntegersConvertor.SHORT);
        convertors.put(Float.class, new String2FloatConvertor());
        convertors.put(Double.class, new String2DoubleConvertor());
        convertors.put(Character.class, new String2CharConvertor());
        convertors.put(CharSequence.class, new String2StringConvertor());
        convertors.put(Boolean.class, new String2BooleanConvertor());
        convertors.put(Long.class, String2IntegersConvertor.LONG);
        convertors.put(String.class, new String2StringConvertor());
        convertors.put(Date.class, new String2DateConvertor());
        convertors.put(LocalDate.class, String2TemporalConvertor.LOCAL_DATE);
        convertors.put(LocalDateTime.class, new String2LocalDateTimeConvertor());
        convertors.put(LocalTime.class, String2TemporalConvertor.LOCAL_TIME);
        convertors.put(ZonedDateTime.class, String2TemporalConvertor.ZONED_DATE_TIME);
        convertors.put(Instant.class, String2TemporalConvertor.INSTANT);
        convertors.put(Calendar.class, new String2CalendarConvertor());
        convertors.put(Class.class, new String2ClassConvertor());
        convertors.put(IOpenClass.class, new String2OpenClassConvertor());
        convertors.put(IntRange.class, nullSafe(IntRange::new));
        convertors.put(DoubleRange.class, nullSafe(DoubleRange::new));
        convertors.put(CharRange.class, nullSafe(CharRange::new));
        convertors.put(StringRange.class, nullSafe(StringRange::new));
        convertors.put(BigInteger.class, new String2BigIntegerConvertor());
        convertors.put(BigDecimal.class, new String2BigDecimalConvertor());
        convertors.put(Locale.class, nullSafe(Locale::forLanguageTag));
        convertorsCache.putAll(convertors);
    }

    public static <T> T parse(Class<T> clazz, String data, IBindingContext bindingContext) {
        if (data == null) {
            return null;
        }
        IString2DataConvertor<T> convertor = getConvertor(clazz);
        if (convertor instanceof IString2DataConverterWithContext) {
            @SuppressWarnings("unchecked")
            IString2DataConverterWithContext<T> convertorCxt = (IString2DataConverterWithContext<T>) convertor;
            return convertorCxt.parse(data, null, bindingContext);
        }

        return convertor.parse(data, null);
    }

    @SuppressWarnings("unchecked")
    public static <T> IString2DataConvertor<T> getConvertor(Class<T> clazz) {
        // The common converters never change, so they are read without the lock
        var common = (IString2DataConvertor<T>) convertors.get(clazz);
        return common != null ? common : getCachedConvertor(clazz);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static synchronized <T> IString2DataConvertor<T> getCachedConvertor(Class<T> clazz) {
        if (convertorsCache.containsKey(clazz)) {
            return convertorsCache.get(clazz);
        }

        IString2DataConvertor<T> convertor;

        // String2EnumConvertor and String2ConstructorConvertor hold a strong reference to the class,
        // so its class loader can be unloaded only after unregisterClassLoader().
        if (clazz.isEnum()) {
            convertor = new String2EnumConvertor(clazz);
        } else if (clazz.isArray()) {
            Class<?> componentType = clazz.getComponentType();
            convertor = new String2ArrayConvertor(componentType);
        } else {
            convertor = new String2ConstructorConvertor<>(clazz);
        }

        convertorsCache.put(clazz, convertor);

        return convertor;
    }

    private static <T> IString2DataConvertor<T> nullSafe(Function<String, T> parser) {
        return (data, format) -> data == null ? null : parser.apply(data);
    }

    /**
     * Unregister all Classes from the specified class loader.
     *
     * @param classLoader ClassLoader to unregister.
     */
    public static synchronized void unregisterClassLoader(ClassLoader classLoader) {
        // Don't remove common converters
        convertorsCache.keySet()
                .removeIf(clazz -> !convertors.containsKey(clazz) && isLoadedBy(clazz.getClassLoader(), classLoader));
    }

    private static boolean isLoadedBy(ClassLoader cl, ClassLoader classLoader) {
        return cl == classLoader || classLoader instanceof OpenLClassLoader loader && loader.containsClassLoader(cl);
    }
}
