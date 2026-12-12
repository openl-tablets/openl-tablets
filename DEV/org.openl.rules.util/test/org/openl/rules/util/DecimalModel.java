package org.openl.rules.util;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * The values doubles count as in the decimal arithmetic, computed with {@link BigDecimal}: the reference the fast
 * arithmetic is tested against.
 */
final class DecimalModel {

    private static final MathContext SHOWN_DIGITS = new MathContext(15, RoundingMode.HALF_EVEN);

    /** The smallest magnitude that rounds to an infinity: halfway from the largest double to 2^1024. */
    private static final BigDecimal OVERFLOW = new BigDecimal(Double.MAX_VALUE)
        .add(new BigDecimal(Math.ulp(Double.MAX_VALUE)).divide(BigDecimal.TWO));

    private DecimalModel() {
        // Utility class
    }

    /**
     * The value a double counts as: itself when it is a computed number, its shortest decimal otherwise.
     */
    static BigDecimal value(double x) {
        return isComputed(x) ? Decimal.exactValue(x) : BigDecimal.valueOf(x);
    }

    /**
     * A number with a fraction whose shortest decimal has more than 15 digits.
     */
    static boolean isComputed(double x) {
        return Double.isFinite(x) && Math.rint(x) != x && BigDecimal.valueOf(x).stripTrailingZeros().precision() > 15;
    }

    /**
     * The double nearest to the exact quotient of the values, the even one of two as near.
     * <p>
     * The quotient is not divided out to all its digits: the doubles next to a close estimate are compared by how far
     * they are from it. A quotient beyond the doubles is an infinity, as {@link BigDecimal#doubleValue()} gives.
     */
    static double quotient(BigDecimal dividend, BigDecimal divisor) {
        if (dividend.abs().compareTo(OVERFLOW.multiply(divisor.abs())) >= 0) {
            return dividend.signum() == divisor.signum() ? Double.POSITIVE_INFINITY : Double.NEGATIVE_INFINITY;
        }
        var nearest = dividend.divide(divisor, MathContext.DECIMAL128).doubleValue();
        var distance = distance(nearest, dividend, divisor);
        for (var candidate : new double[] {Math.nextDown(nearest), Math.nextUp(nearest)}) {
            var order = Double.isFinite(candidate) ? distance(candidate, dividend, divisor).compareTo(distance) : 1;
            if (order < 0 || order == 0 && (Double.doubleToRawLongBits(candidate) & 1) == 0) {
                nearest = candidate;
                distance = distance(candidate, dividend, divisor);
            }
        }
        return nearest;
    }

    /** How far {@code q} is from the quotient, times the divisor. */
    private static BigDecimal distance(double q, BigDecimal dividend, BigDecimal divisor) {
        return new BigDecimal(q).multiply(divisor).subtract(dividend).abs();
    }

    /**
     * The rounding a computed number carries: twice its last place.
     */
    static double rounding(double x) {
        return isComputed(x) ? 2 * Math.ulp(x) : 0.0;
    }

    /**
     * The decimal of at most 13 digits that {@code r} shows rounded to 15, when it lies within the {@code rounding}.
     */
    static double snap(double r, double rounding) {
        var abs = Math.abs(r);
        if (rounding == 0 || !(abs >= 0x1p-900 && abs <= 0x1p900)) {
            return r;
        }
        var shown = BigDecimal.valueOf(r).round(SHOWN_DIGITS).stripTrailingZeros();
        var near = shown.precision() <= 13 && Decimal.exactValue(r).subtract(shown).abs().doubleValue() <= rounding;
        return near ? shown.doubleValue() : r;
    }
}
