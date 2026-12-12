package org.openl.rules.serialization;

import java.math.BigDecimal;

/**
 * Writes a floating point number without the scientific notation.
 *
 * @author Yury Molchan
 */
final class PlainNumbers {

    private PlainNumbers() {
    }

    /**
     * The digits of a number as {@link Double#toString} or {@link Float#toString} gives them, without an exponent.
     *
     * <p>A text with no exponent is written as it is, which most numbers are; a zero is written without its sign, as
     * a decimal has none.
     */
    static String plain(String number) {
        if (number.indexOf('E') >= 0) {
            return new BigDecimal(number).toPlainString();
        }
        return number.charAt(0) == '-' && isZero(number) ? number.substring(1) : number;
    }

    private static boolean isZero(String number) {
        for (var i = 1; i < number.length(); i++) {
            var c = number.charAt(i);
            if (c != '0' && c != '.') {
                return false;
            }
        }
        return true;
    }
}
