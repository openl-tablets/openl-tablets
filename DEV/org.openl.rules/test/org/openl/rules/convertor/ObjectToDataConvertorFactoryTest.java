package org.openl.rules.convertor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import org.openl.rules.convertor.ObjectToDataConvertorFactory.MatchedConstructorConvertor;
import org.openl.rules.convertor.ObjectToDataConvertorFactory.StaticMethodConvertor;
import org.openl.rules.helpers.IntRange;

class ObjectToDataConvertorFactoryTest {

    @Test
    void testInteger2Double() {
        IObjectToDataConvertor convertor = ObjectToDataConvertorFactory.getConvertor(Double.class, Integer.class);
        assertNotNull(convertor);
        assertInstanceOf(MatchedConstructorConvertor.class, convertor);

        var value = (Double) convertor.convert(2333);
        assertEquals(2333, value, 0);
    }

    @Test
    void testDoublePrimitive2BigDecimal() {
        // when converting from double to BigDecimal, converter that uses BigDecimal.valueOf(double a) method will be
        // used.
        //
        IObjectToDataConvertor convertor = ObjectToDataConvertorFactory.getConvertor(BigDecimal.class, double.class);
        assertNotNull(convertor);
        assertInstanceOf(StaticMethodConvertor.class, convertor);

        var value = (BigDecimal) convertor.convert(23.5666);
        assertEquals("23.5666", value.toString());
    }

    @Test
    void testDouble2BigDecimal() {
        // when converting from Double to BigDecimal, converter that uses BigDecimal(double a) constructor will be used.
        //
        IObjectToDataConvertor convertor = ObjectToDataConvertorFactory.getConvertor(BigDecimal.class, Double.class);
        assertNotNull(convertor);
        assertInstanceOf(MatchedConstructorConvertor.class, convertor);

        var valueToConvert = 23.5666;

        var value = (BigDecimal) convertor.convert(valueToConvert);
        assertEquals(valueToConvert, value.doubleValue(), 0);
    }

    @Test
    void testDoublePrimitive2String() {
        IObjectToDataConvertor convertor = ObjectToDataConvertorFactory.getConvertor(String.class, double.class);
        assertNotNull(convertor);
        assertInstanceOf(StaticMethodConvertor.class, convertor);

        assertEquals("13.356", convertor.convert(13.356));
    }

    @Test
    void testDouble2String() {
        IObjectToDataConvertor convertor = ObjectToDataConvertorFactory.getConvertor(String.class, Double.class);
        assertNotNull(convertor);
        assertInstanceOf(StaticMethodConvertor.class, convertor);

        assertEquals("13.356", convertor.convert(13.356));
    }

    @Test
    void failsToConvertBetweenUnrelatedTypes() {
        var convertor = ObjectToDataConvertorFactory.getConvertor(Thread.class, Integer.class);
        assertSame(ObjectToDataConvertorFactory.NO_Convertor, convertor);

        assertThrows(UnsupportedOperationException.class, () -> convertor.convert(1));
    }

    @Test
    void testUnregisterClassLoader() {
        var convertor = ObjectToDataConvertorFactory.getConvertor(Amount.class, double.class);
        var common = ObjectToDataConvertorFactory.getConvertor(IntRange.class, Integer.class);
        assertSame(convertor, ObjectToDataConvertorFactory.getConvertor(Amount.class, double.class));

        ObjectToDataConvertorFactory.unregisterClassLoader(Amount.class.getClassLoader());

        // the convertor of a class of the class loader is found again, the common ones stay
        var found = ObjectToDataConvertorFactory.getConvertor(Amount.class, double.class);
        assertNotSame(convertor, found);
        assertEquals(2.5, ((Amount) found.convert(2.5)).value(), 0);
        assertSame(common, ObjectToDataConvertorFactory.getConvertor(IntRange.class, Integer.class));
    }

    public record Amount(double value) {
        public static Amount valueOf(double value) {
            return new Amount(value);
        }
    }
}
