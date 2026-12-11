package org.openl.rules.convertor;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.ParsePosition;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

import org.jspecify.annotations.Nullable;

/**
 * A base converter class which implements logic for parsing Java's numbers. This converter uses US locale for parsing
 * numbers.
 *
 * @param <T> type of a number
 * @author Yury Molchan
 */
abstract class String2NumberConverter<T extends Number> implements IString2DataConvertor<T> {

    /** The default format, built on the first use: a copy of it costs less than a new one. */
    private final AtomicReference<@Nullable DecimalFormat> defaultFormat = new AtomicReference<>();

    /**
     * Parse an input string to a number. If the input string is null then null will be returned.
     * <p>
     * A percent value, such as {@code 17.5%}, is divided by 100. A whole number type takes it only when the result has
     * no fraction, so {@code 300%} is 3 and {@code 250%} cannot be parsed.
     * <p>
     * An exponent is written with a small or a capital letter, so {@code 1.5e3} and {@code 1.5E3} are the same number.
     * <p>
     * Without a format, commas may group the thousands of the whole part, as in {@code 1,000.00} or {@code 12,345,678}.
     * A comma between other digits, as in {@code 12,34.00} or {@code 1,00,000}, makes the text not a number. A format
     * reads commas as it defines them.
     * <p>
     * Without a format, a capital {@code K}, {@code M} or {@code B} at the end multiplies the number by a thousand, a
     * million or a billion, as in {@code 3323K} or {@code 1.5M}. A whole number type takes it only when the result has
     * no fraction, so {@code 1.5K} is 1500 and {@code 1.0005K} cannot be parsed.
     *
     * @param data   an input string to parse
     * @param format a format of parsed string. If it is null then a default format will be used.
     * @return a number or null
     * @throws NumberFormatException if the specified string cannot be parsed
     */
    @Override
    public T parse(String data, String format) {
        if (data == null) {
            return null;
        }
        if (data.isEmpty()) {
            throw new NumberFormatException("Cannot convert an empty string to a number.");
        }
        if ("%".equals(data)) {
            throw new NumberFormatException("Cannot convert '%' to a number.");
        }
        var df = formatterOf(format);
        var text = data;
        var percent = data.endsWith("%");
        if (percent) {
            // Configure to parse percents
            df.setMultiplier(100);
            text = data.substring(0, data.length() - 1);
        }
        if (format == null) {
            text = NumberNotation.removeThousandsSeparators(text);
            var multiplier = NumberNotation.multiplier(text.charAt(text.length() - 1));
            if (multiplier > 1 && !percent) {
                return parseMultiplied(data, text.substring(0, text.length() - 1), multiplier, df);
            }
        }
        var position = new ParsePosition(0);
        var number = parseNumber(df, text, position);
        if (position.getIndex() < text.length() || df.isParseIntegerOnly() && hasFraction(number)) {
            throw notANumber(data);
        }
        return convert(number, text);
    }

    /**
     * Parses the text from the start of the position, as {@link DecimalFormat#parse(String, ParsePosition)} does.
     * <p>
     * An exponent may also be written with a small letter, and with a plus sign before its digits, as in
     * {@code 1.5E+3}. A small letter in a prefix or a suffix of the format is read as written.
     */
    private static Number parseNumber(DecimalFormat df, String text, ParsePosition position) {
        var number = df.parse(text, position);
        var stop = position.getIndex();
        if (stop < text.length() && (text.charAt(stop) == 'e' || text.charAt(stop) == 'E')) {
            // DecimalFormat reads only the capital exponent letter of its symbols, and no plus sign after it
            var plus = text.startsWith("+", stop + 1) ? 1 : 0;
            position.setIndex(0);
            number = df.parse(text.substring(0, stop) + 'E' + text.substring(stop + 1 + plus), position);
            if (position.getIndex() > stop) {
                position.setIndex(position.getIndex() + plus);
            }
        }
        return number;
    }

    /**
     * Parses a number written with a multiplier suffix, such as {@code 2.5K}, and multiplies it exactly.
     */
    private T parseMultiplied(String data, String number, long multiplier, DecimalFormat df) {
        BigDecimal value;
        try {
            value = new BigDecimal(number).multiply(BigDecimal.valueOf(multiplier));
        } catch (NumberFormatException e) {
            throw notANumber(data);
        }
        if (df.isParseIntegerOnly() && hasFraction(value)) {
            throw notANumber(data);
        }
        return convert(value, data);
    }

    static NumberFormatException notANumber(String data) {
        return new NumberFormatException("Cannot convert '%s' to a number.".formatted(data));
    }

    /**
     * Checks whether a number parsed as {@link BigDecimal} has a fraction, as the quotient of {@code 250%} has.
     */
    private static boolean hasFraction(Number number) {
        return number instanceof BigDecimal decimal && decimal.stripTrailingZeros().scale() > 0;
    }

    /**
     * Converts a number to the required type. Also this method should check range of numbers for avoiding overflows and
     * check type of numbers.
     *
     * @param data   a parsed string to the number
     * @return a wrapped primitive type
     */
    abstract T convert(Number number, String data);

    /**
     * The format to parse a text with, which the caller may change. The default format is built once and copied.
     */
    DecimalFormat formatterOf(@Nullable String format) {
        if (format != null) {
            return getFormatter(format);
        }
        var prototype = defaultFormat.get();
        if (prototype == null) {
            prototype = getFormatter(null);
            defaultFormat.set(prototype);
        }
        return (DecimalFormat) prototype.clone();
    }

    DecimalFormat getFormatter(@Nullable String format) {
        // Reset using a default locale and set force the US locale.
        var symbols = new DecimalFormatSymbols(Locale.US);
        symbols.setInfinity("Infinity");
        symbols.setNaN("NaN");

        // NOTE!!! Using new DecimalFormat(format), depends on the users locale.
        // E.g. if locale on the users machine is ru_RU, the ','(comma) delimiter will
        // be used. It is not appropriate for many cases, e.g. formatting the value for writing its
        // value to the Java class(Java expects '.' dot delimiter).
        //
        // NOTE2 DecimalFormat uses <code>RoundingMode.HALF_EVEN</code> by default. This is also known as banker's
        // rounding.
        // It is not the same as math rounding (normal/usual rounding) which is <code>RoundingMode.HALF_UP</code>
        //
        DecimalFormat df;
        if (format != null) {
            df = new DecimalFormat(format, symbols);
        } else {
            df = new DecimalFormat("", symbols);
            df.setGroupingUsed(false);
            df.setMinimumIntegerDigits(1);
        }
        return df;
    }
}
