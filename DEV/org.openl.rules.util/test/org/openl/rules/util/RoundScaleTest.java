package org.openl.rules.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.SplittableRandom;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;

/**
 * Rounding a {@code double} to decimal places gives the value its decimal digits round to, the very same
 * {@code double}, whether the digits are made or not.
 *
 * @author Yury Molchan
 */
class RoundScaleTest {

    private static final int SCALES = 18;

    @Test
    void roundsRandomValuesAsTheirDigitsDo() {
        var random = new SplittableRandom(20261212);
        for (var i = 0; i < 2_000_000; i++) {
            var magnitude = Math.pow(10, random.nextInt(-8, 16));
            check(random.nextDouble(-1, 1) * magnitude, random.nextInt(-3, SCALES));
        }
    }

    @Test
    void roundsDecimalsWrittenWithFewPlacesAsTheirDigitsDo() {
        var random = new SplittableRandom(1212);
        for (var i = 0; i < 2_000_000; i++) {
            var places = random.nextInt(0, 12);
            var digits = random.nextLong(-10_000_000_000L, 10_000_000_000L);
            var value = BigDecimal.valueOf(digits, places).doubleValue();
            check(value, random.nextInt(-2, SCALES));
        }
    }

    @Test
    void roundsHalvesAndTheirNeighboursAsTheirDigitsDo() {
        var random = new SplittableRandom(26);
        for (var i = 0; i < 500_000; i++) {
            var scale = random.nextInt(0, 12);
            var half = BigDecimal.valueOf(random.nextLong(-1_000_000_000L, 1_000_000_000L) * 10 + 5, scale + 1);
            var value = half.doubleValue();
            check(value, scale);
            check(Math.nextUp(value), scale);
            check(Math.nextDown(value), scale);
            check(Math.nextUp(Math.nextUp(value)), scale);
            check(Math.nextDown(Math.nextDown(value)), scale);
        }
    }

    @Test
    void roundsWholeNumbersAndTinyValuesAsTheirDigitsDo() {
        double[] values = {1, -1, 100, 1e7, 1.2345678e7, 12345678.123, 1e15, 4.5e15, 0x1p52, 0x1p53, 1e-5, -1e-5,
            Double.MIN_VALUE, -Double.MIN_VALUE, Double.MAX_VALUE, 0.1, 0.15, 2.675, -2.675, 1 - 1e-16, 0.49999999999999994};
        for (var value : values) {
            for (var scale = -3; scale < SCALES; scale++) {
                check(value, scale);
                check(Math.nextUp(value), scale);
                check(Math.nextDown(value), scale);
            }
        }
    }

    @Test
    void keepsDecimalsThatHaveThePlacesAlready() {
        var random = new SplittableRandom(40);
        for (var i = 0; i < 2_000_000; i++) {
            var scale = random.nextInt(0, 16);
            var digits = random.nextLong(-1_000_000_000_000_000L, 1_000_000_000_000_000L) / (1L << random.nextInt(60));
            var value = BigDecimal.valueOf(digits, scale).doubleValue();
            check(value, scale);
            check(value, scale + 1);
            check(Math.nextUp(value), scale);
            check(Math.nextDown(value), scale);
        }
    }

    @Test
    void keepsAValueThatHasThePlaces() {
        Double amount = 12.35;

        assertEquals(amount, Round.round(amount, 2));
        assertEquals(amount, Round.round(amount, 2, RoundingMode.UNNECESSARY));
        assertEquals(12.3, Round.round(amount, 1, RoundingMode.DOWN));
        assertEquals(12.4, Round.round(amount, 1, RoundingMode.HALF_EVEN));
    }

    @Test
    void failsOnAnEmptyRoundingMode() {
        Double amount = 2.5;

        // The value has the places already and is a midpoint of the next one: no shortcut may skip the mode
        assertThrows(NullPointerException.class, () -> Round.round(amount, 1, (RoundingMode) null));
        assertThrows(NullPointerException.class, () -> Round.round(amount, 0, (RoundingMode) null));
        assertThrows(NullPointerException.class, () -> Round.round(2.34, 1, (RoundingMode) null));
    }

    private static void check(double value, int scale) {
        double expected = byDigits(value, scale);
        double actual = Round.round(value, scale);
        if (Double.doubleToRawLongBits(expected) != Double.doubleToRawLongBits(actual)) {
            fail("round(" + value + ", " + scale + "): expected " + expected + " but was " + actual);
        }
        assertEquals(expected, actual);
        var modes = RoundingMode.values();
        var mode = modes[(int) Math.floorMod(Double.doubleToRawLongBits(value) + scale, modes.length)];
        var byMode = byDigits(value, scale, mode);
        var actualByMode = rounded(() -> Round.round((Double) value, scale, mode));
        if (!Objects.equals(byMode, actualByMode)) {
            fail("round(" + value + ", " + scale + ", " + mode + "): expected " + byMode + " but was " + actualByMode);
        }
    }

    /** Rounds as the decimal digits of the value do, by the given mode: an exception is the name of its class. */
    private static Object byDigits(double value, int scale, RoundingMode mode) {
        if (value == 0 || !Double.isFinite(value)) {
            return Double.doubleToRawLongBits(value);
        }
        return rounded(() -> BigDecimal.valueOf(value).setScale(scale, mode).doubleValue());
    }

    private static Object rounded(Supplier<Double> rounding) {
        try {
            return Double.doubleToRawLongBits(rounding.get());
        } catch (ArithmeticException e) {
            return e.getClass().getName();
        }
    }

    /** Rounds as the decimal digits of the value do. */
    private static double byDigits(double value, int scale) {
        if (value == 0 || !Double.isFinite(value) || BigDecimal.valueOf(value).scale() < scale) {
            return value;
        }
        var corrected = value == Math.rint(value) ? value : value + Math.copySign(Math.ulp(value), value);
        if (corrected == 0 || !Double.isFinite(corrected)) {
            return corrected;
        }
        return BigDecimal.valueOf(corrected).setScale(scale, RoundingMode.HALF_UP).doubleValue();
    }
}
