package org.openl.rules.datatype.binding;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Month;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import org.openl.classloader.ClassLoaderUtils;
import org.openl.classloader.OpenLClassLoader;
import org.openl.gen.FieldDescription;
import org.openl.rules.datatype.gen.JavaBeanClassBuilder;
import org.openl.rules.helpers.DoubleRange;
import org.openl.rules.helpers.IntRange;

class SimpleBeanByteCodeGeneratorTest {

    @Test
    void testStringFields() {
        var fields = getFields(new FieldDescription(String.class.getName()));
        assertNotNull(getBeanClass("my.test.StringBean", fields));
    }

    @Test
    void testDate() {
        var fields = getFields(new FieldDescription(Date.class.getName()));
        assertNotNull(getBeanClass("my.test.DateBean", fields));
    }

    @Test
    void defaultDateTimesKeepTheirFractionsOfASecond() throws ReflectiveOperationException {
        var date = new Date(1_600_000_000_123L);
        var time = LocalTime.of(10, 15, 30, 123_456_789);
        var dateTime = LocalDateTime.of(2020, Month.SEPTEMBER, 13, 12, 26, 40, 987_654_321);
        var instant = Instant.ofEpochSecond(1_600_000_000L, 123_456_789);
        var fields = new HashMap<String, FieldDescription>();
        fields.put("date", withDefault(Date.class, date));
        fields.put("time", withDefault(LocalTime.class, time));
        fields.put("dateTime", withDefault(LocalDateTime.class, dateTime));
        fields.put("instant", withDefault(Instant.class, instant));

        var clazz = getBeanClass("my.test.DefaultDateTimesBean", fields);
        var bean = clazz.getDeclaredConstructor().newInstance();

        assertEquals(date, clazz.getMethod("getDate").invoke(bean));
        assertEquals(time, clazz.getMethod("getTime").invoke(bean));
        assertEquals(dateTime, clazz.getMethod("getDateTime").invoke(bean));
        assertEquals(instant, clazz.getMethod("getInstant").invoke(bean));
    }

    private static FieldDescription withDefault(Class<?> type, Object value) {
        return new FieldDescription(type.getName(), value, value.toString(), null, null, null, null, null, false,
                false);
    }

    @Test
    void testDoubleValue() {
        var fields = getFields(new FieldDescription(Double.class.getName()));
        assertNotNull(getBeanClass("my.test.DoubleValueBean", fields));
    }

    @Test
    void testRanges() {
        var fields = getFields(new FieldDescription(IntRange.class.getName()));
        fields.putAll(getFields(new FieldDescription(DoubleRange.class.getName())));
        assertNotNull(getBeanClass("my.test.RangesBean", fields));
    }

    @Test
    void testBigNumbers() {
        var fields = getFields(new FieldDescription(BigInteger.class.getName()));
        fields.putAll(getFields(new FieldDescription(BigDecimal.class.getName())));
        assertNotNull(getBeanClass("my.test.BigNumbersBean", fields));
    }

    @Test
    void testIntFields() {
        var fields = getFields(new FieldDescription(int.class.getName()));
        fields.putAll(getFields(new FieldDescription(Integer.class.getName())));
        assertNotNull(getBeanClass("my.test.IntBean", fields));
    }

    @Test
    void testFloatFields() {
        var fields = getFields(new FieldDescription(float.class.getName()));
        fields.putAll(getFields(new FieldDescription(Float.class.getName())));
        assertNotNull(getBeanClass("my.test.FloatBean", fields));
    }

    @Test
    void testBooleanFields() {
        var fields = getFields(new FieldDescription(boolean.class.getName()));
        fields.putAll(getFields(new FieldDescription(Boolean.class.getName())));
        assertNotNull(getBeanClass("my.test.BooleanBean", fields));
    }

    @Test
    void testCharFields() {
        var fields = getFields(new FieldDescription(char.class.getName()));
        fields.putAll(getFields(new FieldDescription(Character.class.getName())));
        assertNotNull(getBeanClass("my.test.CharBean", fields));
    }

    @Test
    void testByteFields() {
        var fields = getFields(new FieldDescription(byte.class.getName()));
        fields.putAll(getFields(new FieldDescription(Byte.class.getName())));
        assertNotNull(getBeanClass("my.test.ByteBean", fields));
    }

    @Test
    void testShortFields() {
        var fields = getFields(new FieldDescription(short.class.getName()));
        fields.putAll(getFields(new FieldDescription(Short.class.getName())));
        assertNotNull(getBeanClass("my.test.ShortBean", fields));
    }

    @Test
    void testLongFields() {
        var fields = getFields(new FieldDescription(long.class.getName()));
        fields.putAll(getFields(new FieldDescription(Long.class.getName())));
        assertNotNull(getBeanClass("my.test.LongBean", fields));
    }

    @Test
    void testDoubleFields() {
        var fields = getFields(new FieldDescription(double.class.getName()));
        fields.putAll(getFields(new FieldDescription(Double.class.getName())));
        assertNotNull(getBeanClass("my.test.DoubleBean", fields));
    }

    @Test
    void testIntArrayFields() {
        var fields = getFields(new FieldDescription(int[].class.getName()));
        assertNotNull(getBeanClass("my.test.IntArrayBean", fields));
    }

    @Test
    void testLongArrayFields() {
        var fields = getFields(new FieldDescription(long[].class.getName()));
        assertNotNull(getBeanClass("my.test.LongArrayBean", fields));
    }

    @Test
    void testObjectArrayFields() {
        var fields = getFields(new FieldDescription(Object[].class.getName()));
        assertNotNull(getBeanClass("my.test.ObjectArrayBean", fields));
    }

    @Test
    void testEquals() {
        var fields = getFields(new FieldDescription(String.class.getName()));

        var clazz = getBeanClass("my.test.EqualsTestBean", fields);
        assertNotNull(clazz);

        var instance1 = assertDoesNotThrow(() -> clazz.getDeclaredConstructor().newInstance());
        var instance2 = assertDoesNotThrow(() -> clazz.getDeclaredConstructor().newInstance());
        var equalsMethod = assertDoesNotThrow(() -> clazz.getMethod("equals", Object.class));
        var setFirstField = assertDoesNotThrow(() -> clazz.getMethod("setFirstField", String.class));
        assertTrue(assertDoesNotThrow(() -> (Boolean) equalsMethod.invoke(instance1, instance2)));

        // set field value for one of the instances
        assertNotNull(setFirstField);
        assertDoesNotThrow(() -> setFirstField.invoke(instance1, "TestValue"));
        assertFalse(assertDoesNotThrow(() -> (Boolean) equalsMethod.invoke(instance1, instance2)));
    }

    private Class<?> getBeanClass(String className, Map<String, FieldDescription> fields) {
        var simpleClassLoader = new OpenLClassLoader(
                Thread.currentThread().getContextClassLoader());
        var oldClassLoader = Thread.currentThread().getContextClassLoader();
        try {
            Thread.currentThread().setContextClassLoader(simpleClassLoader);
            var beanBuilder = new JavaBeanClassBuilder(className);
            beanBuilder.addFields(fields);
            var byteCode = beanBuilder.byteCode();
            return ClassLoaderUtils.defineClass(className, byteCode, simpleClassLoader);
        } catch (Exception e) {
            fail();
            return null;
        } finally {
            Thread.currentThread().setContextClassLoader(oldClassLoader);
        }
    }

    private Map<String, FieldDescription> getFields(FieldDescription fieldsType) {
        var fields = new HashMap<String, FieldDescription>();
        fields.put("firstField", fieldsType);
        fields.put("secondField", fieldsType);
        return fields;
    }
}
