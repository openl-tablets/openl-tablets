package org.openl.rules.util;

import java.math.BigDecimal;

import org.jspecify.annotations.Nullable;

import org.openl.rules.annotations.Pure;

/**
 * A set of functions to work with numbers
 */
@Pure
public final class Numbers {

    public static final String POSITIVE_INFINITY_SIGN = "∞";
    public static final String NEGATIVE_INFINITY_SIGN = "-∞";
    public static final String NOT_A_NUMBER = "NaN";

    private static final NumberPattern GROUPED = NumberPattern.of("#,##0.00");

    private Numbers() {
        //Utility class
    }

    /**
     * Converts a number to a string with all its digits and without an exponent.
     * <p>
     * Trailing zeros after the decimal point are omitted: {@code 1234.5678} gives {@code "1234.5678"} and
     * {@code 1000.0} gives {@code "1000"}. Infinite values give {@code "∞"} and {@code "-∞"}, a not-a-number value
     * gives {@code "NaN"}. A {@link BigDecimal} whose scale is beyond ±10000 keeps the exponent, as in
     * {@code "1E+10001"}.
     * <p>
     * Use {@link Round} to round a number and {@link #toString(Number, NumberPattern)} to group its digits.
     *
     * @param number any instance of {@link Number}
     * @return string representation of a given number, or {@code null} for {@code null}
     */
    public static String toString(Number number) {
        if (number == null) {
            return null;
        }
        var notFinite = notFiniteToString(number);
        if (notFinite != null) {
            return notFinite;
        }
        if (number instanceof Double || number instanceof Float) {
            return plainText(number.toString());
        } else if (number instanceof BigDecimal decimal) {
            return toString(decimal);
        }
        return number.toString();
    }

    /**
     * Returns the text of an infinite or not-a-number floating-point value, or {@code null} for any other number.
     */
    private static @Nullable String notFiniteToString(Number number) {
        if (number instanceof Double doubleNumber) {
            if (doubleNumber.isInfinite()) {
                return doubleNumber > 0 ? POSITIVE_INFINITY_SIGN : NEGATIVE_INFINITY_SIGN;
            } else if (doubleNumber.isNaN()) {
                return NOT_A_NUMBER;
            }
        } else if (number instanceof Float floatNumber) {
            if (floatNumber.isInfinite()) {
                return floatNumber > 0 ? POSITIVE_INFINITY_SIGN : NEGATIVE_INFINITY_SIGN;
            } else if (floatNumber.isNaN()) {
                return NOT_A_NUMBER;
            }
        }
        return null;
    }

    /**
     * The text of a floating-point number without an exponent and without a fraction of zeros.
     *
     * <p>The text Java gives has an exponent only for a number below a thousandth or from ten millions, and ends a
     * whole number with {@code .0}.
     */
    private static String plainText(String text) {
        if (text.indexOf('E') >= 0) {
            // the text of the number is more accurate than the number itself
            return toString(new BigDecimal(text));
        }
        var plain = text.endsWith(".0") ? text.substring(0, text.length() - 2) : text;
        return "-0".equals(plain) ? "0" : plain;
    }

    private static String toString(BigDecimal bd) {
        if (bd.scale() > 10000 || bd.scale() < -10000) {
            return bd.toString(); // Avoid DoS
        }
        return bd.stripTrailingZeros().toPlainString();
    }

    /**
     * Formatting method for numbers. Uses {@code pattern} parameter for defining output format.
     *
     * <p>Digits the pattern does not show are rounded half-even on the binary value of the number, so {@code 1.005}
     * gives {@code "1.00"} and {@code 0.125} gives {@code "0.12"} by the {@code 0.00} pattern, where {@link Round}
     * gives 1.01 and 0.13.
     *
     * <p>Format symbols:
     * <table>
     *     <thead>
     *          <tr><th>Symbol&nbsp;</th><th>Location&nbsp;</th><th>Symbol&nbsp;</th><th>Meaning&nbsp;</th></tr>
     *     </thead>
     *     <tbody>
     *          <tr><td>0</td><td>Number</td><td></td><td>Digit</td></tr>
     *          <tr><td>#</td><td>Number</td><td></td><td>Digit, zero shows as absent</td></tr>
     *          <tr><td>.</td><td>Number</td><td>.</td><td>Decimal separator or monetary decimal separator</td></tr>
     *          <tr><td>-</td><td>Number</td><td>-</td><td>Minus sign</td></tr>
     *          <tr><td>,</td><td>Number</td><td>,</td><td>Grouping separator</td></tr>
     *          <tr><td>E</td><td>Number</td><td>E</td><td>Separates mantissa and exponent in scientific notation. Need not be quoted in prefix or suffix.</td></tr>
     *          <tr><td>;</td><td>Subpattern boundary</td><td></td><td>Separates positive and negative subpatterns</td></tr>
     *          <tr><td>%</td><td>Prefix or suffix</td><td>%</td><td>Multiply by 100 and show as percentage</td></tr>
     *          <tr><td>‰</td><td>Prefix or suffix</td><td>‰</td><td>Multiply by 1000 and show as per mille value</td></tr>
     *          <tr><td>'</td><td>Prefix or suffix</td><td></td><td>Used to quote special characters in a prefix or suffix, for example, "'#'#" formats 123 to "#123". To create a single quote itself, use two in a row: "# o''clock".</td></tr>
     *     </tbody>
     * </table>
     * <p/>
     * Some examples:
     * <table border="1">
     *     <thead>
     *          <tr></th><th>Pattern&nbsp;</th><th>Number&nbsp;</th><th>Result&nbsp;</th><th>Comment&nbsp;</th></tr>
     *     </thead>
     *     <tbody>
     *         <tr><td>0000&nbsp;</td><td>42&nbsp;</td><td>0042&nbsp;</td></tr>
     *         <tr><td>0000.000&nbsp;</td><td>42.42&nbsp;</td><td>0042.420&nbsp;</td></tr>
     *         <tr><td>0000.000&nbsp;</td><td>42&nbsp;</td><td>0042.000&nbsp;</td></tr>
     *         <tr><td>#.##&nbsp;</td><td>3000.452&nbsp;</td><td>3000.45&nbsp;</td><td>&nbsp;</td></tr>
     *         <tr><td>#.##&nbsp;</td><td>3000.4&nbsp;</td><td>3000.4&nbsp;</td><td>&nbsp;</td></tr>
     *         <tr><td>#.##&nbsp;</td><td>3000&nbsp;</td><td>3000&nbsp;</td><td>&nbsp;</td></tr>
     *         <tr><td>#,###.#&nbsp;</td><td>12000&nbsp;</td>12,000&nbsp;</td><td>&nbsp;</td></tr>
     *         <tr><td>#0E0&nbsp;</td><td>12000&nbsp;</td>1.2E4&nbsp;</td><td>&nbsp;</td></tr>
     *         <tr><td>003&nbsp;</td><td>&nbsp;</td>&nbsp;</td><td>&nbsp;</td></tr>
     *         <tr><td>000;neg 0&nbsp;</td><td>3&nbsp;</td>003&nbsp;</td><td>&nbsp;</td></tr>
     *         <tr><td>000;neg 0&nbsp;</td><td>-3&nbsp;</td>neg 003&nbsp;</td><td>For negative numbers positive pattern enhanced by negative pattern is used&nbsp;</td></tr>
     *         <tr><td>0%&nbsp;</td><td>0.03&nbsp;</td>3%&nbsp;</td><td>&nbsp;</td></tr>
     *         <tr><td>0‰&nbsp;</td><td>0.03&nbsp;</td>30‰&nbsp;</td><td>&nbsp;</td></tr>
     *         <tr><td>'#'0'%'&nbsp;</td><td>3&nbsp;</td>#3%&nbsp;</td><td>&nbsp;</td></tr>
     *     </tbody>
     * </table>
     *
     * @param number  any instance of {@link Number}
     * @param pattern target pattern
     * @return string representation of a given number.
     */
    public static @Nullable String toString(@Nullable Number number, @Nullable NumberPattern pattern) {
        return number == null || pattern == null ? null : pattern.format(number);
    }

    /**
     * Converts a number to a string with two decimals and the digits grouped by a comma: {@code 1234.5} gives
     * {@code "1,234.50"}. The same as {@link #toString(Number, NumberPattern)} with the {@code #,##0.00} pattern.
     *
     * @param number any instance of {@link Number}
     * @return string representation of a given number, or {@code null} for {@code null}
     */
    public static @Nullable String format(@Nullable Number number) {
        return toString(number, GROUPED);
    }

    /**
     * Converts a number to a string using a pattern. The same as {@link #toString(Number, NumberPattern)}.
     *
     * @param number  any instance of {@link Number}
     * @param pattern target pattern
     * @return string representation of a given number, or {@code null} for {@code null} or an invalid pattern
     */
    public static @Nullable String format(@Nullable Number number, @Nullable NumberPattern pattern) {
        return toString(number, pattern);
    }
}
