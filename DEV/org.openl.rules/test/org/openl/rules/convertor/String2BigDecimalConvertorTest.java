package org.openl.rules.convertor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class String2BigDecimalConvertorTest {

    @Test
    void testConvertPositive() {
        var converter = new String2BigDecimalConvertor();
        var result = converter.parse("1234.56789012345678901234567890", null);
        assertEquals(new BigDecimal("1234.5678901234567890123456789"), result);
    }

    @Test
    void testConvertNegative() {
        var converter = new String2BigDecimalConvertor();
        var result = converter.parse("-12", null);
        assertEquals(BigDecimal.valueOf(-12L), result);
    }

    @Test
    void testConvertWithZeroPrecision() {
        var converter = new String2BigDecimalConvertor();
        var result = converter.parse("4.00", null);
        assertEquals(BigDecimal.valueOf(4), result);
    }

    @Test
    void testConvertWithoutZeroPrecision() {
        var converter = new String2BigDecimalConvertor();
        var result = converter.parse("4", null);
        assertEquals(BigDecimal.valueOf(4), result);
    }

    @ParameterizedTest
    @ValueSource(strings = {"NaN", "Infinity", "-Infinity"})
    void rejectsNotANumber(String text) {
        var converter = new String2BigDecimalConvertor();
        var e = assertThrows(NumberFormatException.class, () -> converter.parse(text, null));
        assertEquals("Cannot convert '%s' to a number.".formatted(text), e.getMessage());
    }
}
