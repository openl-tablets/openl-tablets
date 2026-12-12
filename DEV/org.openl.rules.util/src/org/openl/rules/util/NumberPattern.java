package org.openl.rules.util;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.rules.annotations.CompiledValue;

/**
 * A pattern of {@link Numbers#toString(Number, NumberPattern)}, parsed once.
 *
 * <p>The pattern is written as {@link DecimalFormat} reads it: {@code #,##0.00}. Numbers are written with a dot as
 * the decimal separator and a comma between the groups of digits.
 *
 * @author Yury Molchan
 */
@CompiledValue("Pattern")
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class NumberPattern {

    @EqualsAndHashCode.Include
    private final String text;
    // Never used to format: a format of java.text is not thread-safe, so every call formats with a copy.
    private final DecimalFormat template;

    /**
     * Parses a pattern of a number.
     *
     * @throws IllegalArgumentException when the pattern is not valid, with the reason as its message
     */
    public static NumberPattern of(String text) {
        return new NumberPattern(text, new DecimalFormat(text, DecimalFormatSymbols.getInstance(Locale.US)));
    }

    /**
     * Parses a pattern of a number that is not written in the rules, such as one from a variable or a table cell.
     *
     * @return the pattern, or {@code null} when it is not valid: a number written by no pattern is an empty value
     */
    public static @Nullable NumberPattern orNull(String text) {
        try {
            return of(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** The number written by the pattern. */
    public String format(Number number) {
        return ((DecimalFormat) template.clone()).format(number);
    }

    /** The pattern as it is written. */
    @Override
    public String toString() {
        return text;
    }
}
