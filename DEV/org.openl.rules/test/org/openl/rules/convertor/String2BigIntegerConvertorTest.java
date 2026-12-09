package org.openl.rules.convertor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class String2BigIntegerConvertorTest {

    @Test
    void testConvertPositive() {
        var converter = new String2BigIntegerConvertor();
        var result = converter.parse("123456789012345678901234567890", null);
        assertEquals(new BigInteger("123456789012345678901234567890"), result);
    }

    @Test
    void testConvertNegative() {
        var converter = new String2BigIntegerConvertor();
        var result = converter.parse("-12", null);
        assertEquals(BigInteger.valueOf(-12L), result);
    }

    @Test
    void testConvertNonInteger() {
        var converter = new String2BigIntegerConvertor();
        assertThrows(NumberFormatException.class, () -> converter.parse("1.3", null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"NaN", "Infinity", "-Infinity"})
    void rejectsNotANumber(String text) {
        var converter = new String2BigIntegerConvertor();
        var e = assertThrows(NumberFormatException.class, () -> converter.parse(text, null));
        assertEquals("Cannot convert '%s' to a number.".formatted(text), e.getMessage());
    }
}
