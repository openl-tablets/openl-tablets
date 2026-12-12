package org.openl.rules.util;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import org.openl.rules.annotations.CompiledValue;

/**
 * A pattern of {@link Dates#toString(java.util.Date, DatePattern)} and {@link Dates#toDate(String, DatePattern)},
 * parsed once.
 *
 * <p>The pattern is written as {@link SimpleDateFormat} reads it: {@code yyyy-MM-dd}. A blank pattern is the default
 * one: a date is written as {@code MM/dd/yyyy} and read as {@link Dates#toDate(String)} reads it.
 *
 * @author Yury Molchan
 */
@CompiledValue("Pattern")
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class DatePattern {

    static final String DEFAULT = "MM/dd/yyyy";

    /** The most patterns kept to be found by their text again: rules use a few of them. */
    private static final int KEPT_PATTERNS = 64;

    // A pattern that comes as text on every call, from a variable or a table cell, is found here instead of being
    // made again, so its formats are made once per thread too.
    private static final Map<String, DatePattern> PATTERNS = new ConcurrentHashMap<>();

    @EqualsAndHashCode.Include
    private final String text;
    @Getter(AccessLevel.PACKAGE)
    private final boolean blank;
    /** Whether the pattern reads a year of two digits by the current date. */
    @Getter(AccessLevel.PACKAGE)
    private final boolean shortYear;
    // Never used to format or to read: a format of java.text is not thread-safe, so every thread has a copy.
    private final SimpleDateFormat template;

    // The copies are kept for the life of a thread on purpose: they are JDK classes, which hold no class loader of
    // the rules, and a copy is costly to make.
    @SuppressWarnings("java:S5164")
    private final ThreadLocal<SimpleDateFormat> formats = new ThreadLocal<>();

    /**
     * Parses a pattern of a date.
     *
     * @throws IllegalArgumentException when the pattern is not valid, with the reason as its message
     */
    public static DatePattern of(String text) {
        var pattern = PATTERNS.get(text);
        if (pattern == null) {
            var blank = text.isBlank();
            var formatPattern = blank ? DEFAULT : text;
            pattern = new DatePattern(text,
                    blank,
                    hasShortYear(formatPattern),
                    new SimpleDateFormat(formatPattern, Locale.US));
            if (PATTERNS.size() >= KEPT_PATTERNS) {
                PATTERNS.clear();
            }
            PATTERNS.put(text, pattern);
        }
        return pattern;
    }

    /**
     * The strict format of the pattern in the time zone of the server, as a new one would be.
     *
     * <p>A thread keeps one format of the pattern and prepares it again for every use. So a format is used up before
     * the next one of the same pattern is asked for.
     */
    SimpleDateFormat format() {
        var format = formats.get();
        if (format == null) {
            format = (SimpleDateFormat) template.clone();
            formats.set(format);
        }
        format.setTimeZone(TimeZone.getDefault());
        if (shortYear) {
            // A year of two digits falls within 80 years before and 20 years after the current date
            var calendar = format.getCalendar();
            calendar.setTimeInMillis(System.currentTimeMillis());
            calendar.add(Calendar.YEAR, -80);
            format.set2DigitYearStart(calendar.getTime());
        }
        format.setLenient(false); // Strict matching
        format.getCalendar().set(0, 0, 0, 0, 0, 0); // at
        format.getCalendar().set(Calendar.MILLISECOND, 0);
        return format;
    }

    /**
     * Whether a pattern reads a year of one or two letters, which reads a year of two digits by the current date. A
     * year ({@code y}) and a week year ({@code Y}) are different fields, even when they follow each other.
     */
    static boolean hasShortYear(String pattern) {
        var quoted = false;
        var i = 0;
        while (i < pattern.length()) {
            var c = pattern.charAt(i);
            var next = i + 1;
            if (c == '\'') {
                quoted = !quoted;
            } else if (!quoted && (c == 'y' || c == 'Y')) {
                next = endOfRun(pattern, i);
                if (next - i <= 2) {
                    return true;
                }
            }
            i = next;
        }
        return false;
    }

    /** The index after the letters equal to the one at the given index. */
    private static int endOfRun(String pattern, int from) {
        var end = from + 1;
        while (end < pattern.length() && pattern.charAt(end) == pattern.charAt(from)) {
            end++;
        }
        return end;
    }

    /** The pattern as it is written. */
    @Override
    public String toString() {
        return text;
    }
}
