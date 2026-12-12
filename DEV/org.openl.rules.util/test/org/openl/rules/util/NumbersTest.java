package org.openl.rules.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Locale;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class NumbersTest {
    private static Locale defaultLocale;

    @BeforeAll
    static void setUp() {
        defaultLocale = Locale.getDefault();
        Locale.setDefault(Locale.GERMANY);
    }

    @AfterAll
    static void tearDown() {
        Locale.setDefault(defaultLocale);
    }


    @Test
    void toStringCheckNull() {
        assertNull(Numbers.toString(null));
        assertNull(Numbers.toString(null, NumberPattern.of("")));
        assertNull(Numbers.toString(1, null));
        assertNull(Numbers.toString(null, null));
    }

    @Test
    void format() {
        assertNull(Numbers.format(null));
        assertNull(Numbers.format(null, NumberPattern.of("#,##0.00")));
        assertNull(Numbers.format(1, null));
        assertEquals("1,234.50", Numbers.format(1234.5));
        assertEquals("-0.12", Numbers.format(-0.123));
        assertEquals("1,000,000.00", Numbers.format(1_000_000));
        assertEquals("1,234.50", Numbers.format(1234.5, NumberPattern.of("#,##0.00")));
    }

    @Test
    void toStringForInteger() {
        var number100 = 100;
        assertEquals("100", Numbers.toString(number100));
        assertEquals("0", Numbers.toString(0));

        assertEquals("0100", Numbers.toString(number100, NumberPattern.of("0000")));
        assertEquals("0100.00", Numbers.toString(number100, NumberPattern.of("0000.00")));
        assertEquals("0100", Numbers.toString(number100, NumberPattern.of("0000.#")));
        assertEquals("100", Numbers.toString(number100, NumberPattern.of("#")));
        assertEquals("100", Numbers.toString(number100, NumberPattern.of("#.#")));
        var number12000 = 12000;
        assertEquals("12,000", Numbers.toString(number12000, NumberPattern.of("#,###.###")));
        assertEquals("1.2E4", Numbers.toString(number12000, NumberPattern.of("#0E0")));
        var numberMinus1 = -1;
        assertEquals("neg 001", Numbers.toString(numberMinus1, NumberPattern.of("000;neg 0")));
        var number3 = 3;
        assertEquals("003", Numbers.toString(number3, NumberPattern.of("000;neg 0")));
        assertEquals("300%", Numbers.toString(number3, NumberPattern.of("0%")));
        assertEquals("3000‰", Numbers.toString(number3, NumberPattern.of("0‰")));
        assertEquals("#3%", Numbers.toString(number3, NumberPattern.of("'#'0'%'")));
    }

    @Test
    void toStringCheckException() {
        var error = assertThrows(IllegalArgumentException.class, () -> NumberPattern.of("0.0.0"));
        assertEquals("Multiple decimal separators in pattern \"0.0.0\"", error.getMessage());
    }

    @Test
    void toStringDouble() {
        var number100dot5 = 100.5;
        assertEquals("100.5", Numbers.toString(number100dot5));
        assertEquals("NaN", Numbers.toString(Double.NaN));
        assertEquals("∞", Numbers.toString(Double.POSITIVE_INFINITY));
        assertEquals("-∞", Numbers.toString(Double.NEGATIVE_INFINITY));
        assertEquals("0", Numbers.toString(0.0));
        assertEquals("1000", Numbers.toString(1000d));
        assertEquals("-1000", Numbers.toString(-1000d));
        assertEquals("1234.5678", Numbers.toString(1234.5678));
        assertEquals("0.01", Numbers.toString(0.01d));
        assertEquals("-0.01", Numbers.toString(-0.01d));

        var reallySmallValue = -2.22507385850720143E-30;
        assertEquals("-0.0000000000000000000000000000022250738585072013", Numbers.toString(reallySmallValue));

        assertEquals("100.500", Numbers.toString(number100dot5, NumberPattern.of("0.000")));
        assertEquals("0100.500", Numbers.toString(number100dot5, NumberPattern.of("0000.000")));
        assertEquals("100", Numbers.toString(number100dot5, NumberPattern.of("#")));
        var number100dot51 = 100.51;
        assertEquals("100.5", Numbers.toString(number100dot51, NumberPattern.of("#.0")));
        var number10000dot5 = 10000.5;
        assertEquals("10,000.5", Numbers.toString(number10000dot5, NumberPattern.of("#,###.#")));
        var numberDot12 = 0.12;
        assertEquals("1.2E-1", Numbers.toString(numberDot12, NumberPattern.of("#.#E0")));
        var number1dot1 = 1.1;
        assertEquals("1.1", Numbers.toString(number1dot1, NumberPattern.of("#.#;neg 0")));
        var numberMinus1dot1 = -1.1;
        assertEquals("neg 1.1", Numbers.toString(numberMinus1dot1, NumberPattern.of("#.#;neg 0")));
        var numberDot03 = 0.03;
        assertEquals("3%", Numbers.toString(numberDot03, NumberPattern.of("0%")));
        assertEquals("30‰", Numbers.toString(numberDot03, NumberPattern.of("0‰")));
        var numberDot033 = 0.033;
        assertEquals("#3%%", Numbers.toString(numberDot033, NumberPattern.of("'#'0%'%'")));

        var reallyBigValue = 85070591730234620000000000000000000000D;
        assertEquals("85070591730234620000000000000000000000", Numbers.toString(reallyBigValue));
    }

    @Test
    void toStringBigInteger() {
        var reallyBigValue = BigInteger.valueOf(Long.MAX_VALUE).multiply(BigInteger.valueOf(Long.MAX_VALUE));
        assertEquals("0", Numbers.toString(BigInteger.ZERO));
        assertEquals("1", Numbers.toString(BigInteger.ONE));

        assertEquals("85070591730234615847396907784232501249", Numbers.toString(reallyBigValue));

        assertEquals("85070591730234615847396907784232501249.000", Numbers.toString(reallyBigValue, NumberPattern.of("0.000")));
        assertEquals("85,070591,730234,615847,396907,784232,501249.000", Numbers.toString(reallyBigValue, NumberPattern.of("#,######.000")));
        assertEquals("85E36", Numbers.toString(reallyBigValue, NumberPattern.of("#,#E0")));
        assertEquals("neg 85E36", Numbers.toString(reallyBigValue.negate(), NumberPattern.of("#,#E0;neg 0")));
        assertEquals("8507,059173,023461,584739,690778,423250,124900.0%", Numbers.toString(reallyBigValue, NumberPattern.of("#,######.0%")));
        assertEquals("85070,591730,234615,847396,907784,232501,249000.0‰", Numbers.toString(reallyBigValue, NumberPattern.of("#,######.0‰")));
        assertEquals("#85E36'", Numbers.toString(reallyBigValue, NumberPattern.of("'#'#,#E0''")));
    }

    @Test
    void toStringBigDecimal() {
        var reallyBigValue = BigDecimal.valueOf(Long.MAX_VALUE).multiply(BigDecimal.valueOf(Long.MAX_VALUE));
        assertEquals("85070591730234615847396907784232501249", Numbers.toString(reallyBigValue));
        var reallyBigValueWithPoint = reallyBigValue.divide(BigDecimal.valueOf(1000));
        assertEquals("85070591730234615847396907784232501.249", Numbers.toString(reallyBigValueWithPoint));
        assertEquals("0", Numbers.toString(BigDecimal.ZERO));
        assertEquals("1", Numbers.toString(BigDecimal.ONE));
        assertEquals("1000", Numbers.toString(new BigDecimal("1000.000")));
        assertEquals("1000", Numbers.toString(new BigDecimal("1000")));
        assertEquals("100.001", Numbers.toString(new BigDecimal("100.00100")));
        assertEquals("0.00000001", Numbers.toString(new BigDecimal("0.00000001")));
        assertEquals("0.00000001", Numbers.toString(new BigDecimal("00000000000.000000010000000000000000")));
        assertEquals("10000000000", Numbers.toString(new BigDecimal("1e10")));
        assertEquals("0.0000000001", Numbers.toString(new BigDecimal("1e-10")));
        assertEquals("1" + "0".repeat(10000), Numbers.toString(new BigDecimal("1e10000")));
        assertEquals("0." + "0".repeat(9999) + "1", Numbers.toString(new BigDecimal("1e-10000")));
        assertEquals("1E+10001", Numbers.toString(new BigDecimal("1e10001")));
        assertEquals("1E-10001", Numbers.toString(new BigDecimal("1e-10001")));

        BigDecimal reallySmallValue = BigDecimal.valueOf(-2.2250738585072013E-30);
        assertEquals("-0.0000000000000000000000000000022250738585072013", Numbers.toString(reallySmallValue));

        assertEquals("85070591730234615847396907784232501.249", Numbers.toString(reallyBigValueWithPoint, NumberPattern.of("0.000")));
        assertEquals("85070,591730,234615,847396,907784,232501.249", Numbers.toString(reallyBigValueWithPoint, NumberPattern.of("#,######.000")));
        assertEquals("8.5E34", Numbers.toString(reallyBigValueWithPoint, NumberPattern.of("#,#E0")));
        assertEquals("neg 8.5E34", Numbers.toString(reallyBigValueWithPoint.negate(), NumberPattern.of("#,#E0;neg 0")));
        assertEquals("8,507059,173023,461584,739690,778423,250124.9%", Numbers.toString(reallyBigValueWithPoint, NumberPattern.of("#,######.0%")));
        assertEquals("85,070591,730234,615847,396907,784232,501249.0‰", Numbers.toString(reallyBigValueWithPoint, NumberPattern.of("#,######.0‰")));
        assertEquals("#8.5E34'", Numbers.toString(reallyBigValueWithPoint, NumberPattern.of("'#'#,#E0''")));
    }

    @Test
    void toStringByte() {
        byte number = 124;
        byte negativeNumber = -124;
        assertEquals("124", Numbers.toString(number));
        assertEquals("-124", Numbers.toString(negativeNumber));
    }

    @Test
    void toStringShort() {
        short number = 1025;
        short negativeNumber = -1240;

        assertEquals("1025", Numbers.toString(number));
        assertEquals("-1240", Numbers.toString(negativeNumber));
    }

    @Test
    void testLong() {
        var number = 1234567890123L;
        var negativeNumber = -1234567890123L;

        assertEquals("1234567890123", Numbers.toString(number));
        assertEquals("-1234567890123", Numbers.toString(negativeNumber));
        assertEquals("0", Numbers.toString(0L));
    }

    @Test
    void toStringFloat() {
        var number100dot5 = 100.5f;
        assertEquals("100.5", Numbers.toString(number100dot5));
        assertEquals("NaN", Numbers.toString(Float.NaN));
        assertEquals("∞", Numbers.toString(Float.POSITIVE_INFINITY));
        assertEquals("-∞", Numbers.toString(Float.NEGATIVE_INFINITY));
        assertEquals("0", Numbers.toString(0.0f));
        assertEquals("1000", Numbers.toString(1000f));
        assertEquals("-1000", Numbers.toString(-1000f));
        assertEquals("0.01", Numbers.toString(0.01f));
        assertEquals("-0.01", Numbers.toString(-0.01f));

        var reallySmallValue = -25E-10f;
        assertEquals("-0.0000000025", Numbers.toString(reallySmallValue));

        assertEquals("1.2345", Numbers.toString(1.2345));

        assertEquals("100.500", Numbers.toString(number100dot5, NumberPattern.of("0.000")));
        assertEquals("0100.500", Numbers.toString(number100dot5, NumberPattern.of("0000.000")));
        assertEquals("100", Numbers.toString(number100dot5, NumberPattern.of("#")));
        var number100dot51 = 100.51f;
        assertEquals("100.5", Numbers.toString(number100dot51, NumberPattern.of("#.0")));
        var number10000dot5 = 10000.5f;
        assertEquals("10,000.5", Numbers.toString(number10000dot5, NumberPattern.of("#,###.#")));
        var numberDot12 = 0.12f;
        assertEquals("1.2E-1", Numbers.toString(numberDot12, NumberPattern.of("#.#E0")));
        var number1dot1 = 1.1f;
        assertEquals("1.1", Numbers.toString(number1dot1, NumberPattern.of("#.#;neg 0")));
        var numberMinus1dot1 = -1.1f;
        assertEquals("neg 1.1", Numbers.toString(numberMinus1dot1, NumberPattern.of("#.#;neg 0")));
        var numberDot03 = 0.03f;
        assertEquals("3%", Numbers.toString(numberDot03, NumberPattern.of("0%")));
        assertEquals("30‰", Numbers.toString(numberDot03, NumberPattern.of("0‰")));
        var numberDot033 = 0.033f;
        assertEquals("#3%%", Numbers.toString(numberDot033, NumberPattern.of("'#'0%'%'")));

        var reallyBigValue = 85070590000000000000000000000000000000f;
        assertEquals("85070590000000000000000000000000000000", Numbers.toString(reallyBigValue));
    }

    @Test
    void theTextOfAFloatingPointNumberIsTheTextOfItsDecimal() {
        var random = new java.util.SplittableRandom(3);
        for (var i = 0; i < 20_000; i++) {
            // Whole numbers, fractions, and numbers Java writes with an exponent
            var scale = Math.pow(10, random.nextInt(-8, 12));
            var number = i % 3 == 0 ? random.nextInt(-5000, 5000) * scale : random.nextDouble(-1, 1) * scale;
            var expected = new java.math.BigDecimal(Double.toString(number)).stripTrailingZeros().toPlainString();
            assertEquals(expected, Numbers.toString(number));
            var single = (float) number;
            assertEquals(new java.math.BigDecimal(Float.toString(single)).stripTrailingZeros().toPlainString(),
                    Numbers.toString(single));
        }
        assertEquals("0", Numbers.toString(-0.0));
        assertEquals("0", Numbers.toString(0.0f));
        assertEquals("10000000", Numbers.toString(1.0E7));
        assertEquals("0.0001", Numbers.toString(1.0E-4));
    }
}
