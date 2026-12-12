package org.openl.rules.serialization;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.util.SplittableRandom;

import org.junit.jupiter.api.Test;

/**
 * A floating point number is written as the plain form of its decimal digits.
 *
 * @author Yury Molchan
 */
class PlainNumbersTest {

    @Test
    void writesDoublesAsTheirPlainDecimal() {
        var random = new SplittableRandom(9);
        for (var i = 0; i < 1_000_000; i++) {
            var value = random.nextDouble(-1, 1) * Math.pow(10, random.nextInt(-12, 25));
            check(Double.toString(value));
            check(Double.toString(Math.rint(value * 100) / 100));
        }
        for (var value : new double[]{0.0, -0.0, 1e-3, 9.99e-4, 1e7, 9999999.0, -1e7, Double.MIN_VALUE,
            Double.MAX_VALUE, -Double.MAX_VALUE, 100.0, -100.5}) {
            check(Double.toString(value));
        }
    }

    @Test
    void writesFloatsAsTheirPlainDecimal() {
        var random = new SplittableRandom(10);
        for (var i = 0; i < 1_000_000; i++) {
            check(Float.toString((float) (random.nextDouble(-1, 1) * Math.pow(10, random.nextInt(-12, 25)))));
        }
        for (var value : new float[]{0.0f, -0.0f, Float.MIN_VALUE, Float.MAX_VALUE, -1e7f}) {
            check(Float.toString(value));
        }
    }

    private static void check(String number) {
        assertEquals(new BigDecimal(number).toPlainString(), PlainNumbers.plain(number), number);
    }
}
