package org.openl.rules.util;

import java.text.DateFormat;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.time.Year;
import java.time.ZoneOffset;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

import org.jspecify.annotations.Nullable;

import org.openl.rules.util.dates.DateInterval;
import org.openl.rules.util.dates.DateInterval.Scale;
import org.openl.rules.util.dates.DateInterval.Unit;

/**
 * A set of util methods to work with dates.
 * <p>
 * Note: Days and months begin from 1 (not like in Java from 0). Years begin from 0000.
 * <p>
 * Note: For OpenL rules only! Don't use it in Java code.
 *
 * @author Yury Molchan, Vladyslav Pikus
 */
public final class Dates {

    private Dates() {
        // Utility class
    }

    /**
     * Creates Date object using human numbers for the year and the month. Also validates correctness of the date.
     *
     * @see SimpleDateFormat
     */
    // Date() is a rule function; renaming it breaks the rules that call it.
    @SuppressWarnings("java:S100")
    public static Date Date(int year, int month, int day) {
        return Date(year, month, day, 0, 0, 0, 0);
    }

    /**
     * Creates Date object with hours,and minutes. Also validates correctness of the date.
     *
     * @see SimpleDateFormat
     */
    // Date() is a rule function; renaming it breaks the rules that call it.
    @SuppressWarnings("java:S100")
    public static Date Date(int year, int month, int day, int hours, int minutes) {
        return Date(year, month, day, hours, minutes, 0, 0);
    }

    /**
     * Creates Date object with hours, minutes and seconds. Also validates correctness of the date.
     *
     * @see SimpleDateFormat
     */
    // Date() is a rule function; renaming it breaks the rules that call it.
    @SuppressWarnings("java:S100")
    public static Date Date(int year, int month, int day, int hours, int minutes, int seconds) {
        return Date(year, month, day, hours, minutes, seconds, 0);
    }

    /**
     * Creates Date object with hours, minutes, seconds and milliseconds. Also validates correctness of the date.
     *
     * @see SimpleDateFormat
     */
    // Date() is a rule function; renaming it breaks the rules that call it.
    @SuppressWarnings("java:S100")
    public static Date Date(int year, int month, int day, int hours, int minutes, int seconds, int milliseconds) {
        Calendar calendar = Calendar.getInstance();
        calendar.set(year, month - 1, day, hours, minutes, seconds);
        calendar.set(Calendar.MILLISECOND, milliseconds);
        return timeOf(calendar);
    }

    /**
     * Converts a date to a string using a default pattern. The default pattern is system and setting dependent.
     */
    public static String toString(Date date) {
        return toString(date, "MM/dd/yyyy");
    }

    /**
     * Converts a date to a string using a pattern.
     *
     * @see SimpleDateFormat
     */
    public static String toString(Date date, String pattern) {
        return date == null ? null : getDateFormat(pattern).format(date);
    }

    /**
     * Converts a date to a string using the {@code MM/dd/yyyy} pattern. The same as {@link #toString(Date)}.
     */
    public static @Nullable String format(@Nullable Date date) {
        return toString(date);
    }

    /**
     * Converts a date to a string using a pattern. The same as {@link #toString(Date, String)}.
     *
     * @see SimpleDateFormat
     */
    public static @Nullable String format(@Nullable Date date, @Nullable String pattern) {
        return toString(date, pattern);
    }

    /**
     * Converts a string to a date in the ISO form {@code yyyy-MM-dd} or in the US form {@code MM/dd/yy}.
     * <p>
     * The whole string must be a date: more text after the date gives {@code null}. Blanks around the date are
     * ignored. In the US form, a year of two digits falls within 80 years before and 20 years after the current date,
     * and any other year is read as written.
     *
     * @return the date, or {@code null} for a blank string or a string that is not a date
     */
    public static @Nullable Date toDate(@Nullable String str) {
        var isoDate = toDate(str, "yyyy-MM-dd");
        return isoDate != null ? isoDate : toDate(str, "MM/dd/yy");
    }

    /**
     * Converts a string to a date using a pattern.
     * <p>
     * The whole string must match the pattern: more text after the date gives {@code null}. Blanks around the date
     * are ignored. An empty or blank pattern reads the same forms as {@link #toDate(String)}.
     *
     * @return the date, or {@code null} for a blank string or a string that does not match the pattern
     * @see SimpleDateFormat
     */
    public static @Nullable Date toDate(@Nullable String str, @Nullable String pattern) {
        if (pattern == null || pattern.isBlank()) {
            return toDate(str);
        }
        return str == null || str.isBlank() ? null : parse(str.strip(), pattern);
    }


    /**
     * Set time in hh:mm:00.000 without changing the date
     */
    public static Date setTime(Date date, int hours, int minutes) {
        return set(date, Calendar.HOUR_OF_DAY, hours, Calendar.MINUTE, minutes);
    }

    /**
     * Set time in hh:mm:ss.000 without changing the date
     */
    public static Date setTime(Date date, int hours, int minutes, int seconds) {
        return set(date, Calendar.HOUR_OF_DAY, hours, Calendar.MINUTE, minutes, Calendar.SECOND, seconds);
    }

    /**
     * Set time in hh:mm:ss.xxx without changing the date
     */
    public static Date setTime(Date date, int hours, int minutes, int seconds, int milliseconds) {
        return set(date,
                Calendar.HOUR_OF_DAY, hours,
                Calendar.MINUTE, minutes,
                Calendar.SECOND, seconds,
                Calendar.MILLISECOND, milliseconds);
    }

    /**
     * Set date in yyyy-mm-dd without changing the time
     */
    public static Date setDate(Date date, int year, int month, int day) {
        return set(date, Calendar.YEAR, year, Calendar.MONTH, month - 1, Calendar.DATE, day);
    }

    /** Sets calendar fields of a date, given as pairs of a field and its value; an invalid value gives null. */
    private static @Nullable Date set(@Nullable Date date, int... fieldsAndValues) {
        if (date == null) {
            return null;
        }
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(date);
        for (var i = 0; i < fieldsAndValues.length; i += 2) {
            calendar.set(fieldsAndValues[i], fieldsAndValues[i + 1]);
        }
        return timeOf(calendar);
    }

    /**
     * The date the fields of a calendar make, or {@code null} when they make no date.
     *
     * <p>A local time that a change of the clocks skips, such as midnight of some days in some zones, is moved forward
     * by the length of the skip, as {@code toDate} reads it.
     */
    private static @Nullable Date timeOf(Calendar calendar) {
        var date = strictTime((Calendar) calendar.clone());
        if (date == null) {
            // Where the clocks never change, the fields of a skipped local time make a date
            var steady = (Calendar) calendar.clone();
            steady.setTimeZone(TimeZone.getTimeZone(ZoneOffset.UTC));
            date = strictTime(steady) == null ? null : calendar.getTime();
        }
        return date;
    }

    private static @Nullable Date strictTime(Calendar calendar) {
        calendar.setLenient(false);
        try {
            return calendar.getTime();
        } catch (IllegalArgumentException ignored) {
            // return null for invalid date arguments
            return null;
        }
    }

    /**
     * Check if date is in the leap year
     *
     * @return true if year is leap, otherwise false
     */
    public static @Nullable Boolean isLeap(Date date) {
        if (date == null) {
            return null;
        }
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(date);
        return Year.isLeap(calendar.get(Calendar.YEAR));
    }

    /**
     * Check if date is in the leap year
     *
     * @return true if year is leap, otherwise false
     */
    public static @Nullable Boolean isLeap(Integer year) {
        if (year == null) {
            return null;
        }
        return Year.isLeap(year);
    }

    /**
     * Reads a date strictly. A local time that a change of the clocks skips is moved forward by the length of the skip.
     */
    private static @Nullable Date parse(String str, String pattern) {
        var date = parse(str, getDateFormat(pattern));
        if (date == null) {
            // Where the clocks never change, the text of a skipped local time is a date
            var steady = getDateFormat(pattern);
            steady.setTimeZone(TimeZone.getTimeZone(ZoneOffset.UTC));
            var lenient = getDateFormat(pattern);
            lenient.setLenient(true);
            date = parse(str, steady) == null ? null : parse(str, lenient);
        }
        return date;
    }

    private static @Nullable Date parse(String str, DateFormat format) {
        var position = new ParsePosition(0);
        var date = format.parse(str, position);
        return position.getIndex() == str.length() ? date : null;
    }

    private static DateFormat getDateFormat(String pattern) {
        var df = new SimpleDateFormat(isEmpty(pattern) ? "MM/dd/yyyy" : pattern, Locale.US);
        df.setLenient(false); // Strict matching
        df.getCalendar().set(0, 0, 0, 0, 0, 0); // at
        df.getCalendar().set(Calendar.MILLISECOND, 0);
        return df;
    }

    /**
     * Calculate difference between two dates
     *
     * @param unitName  method type
     * @return difference between two dates, or {@code null} when the unit is {@code null} or a date is {@code null}
     * @throws IllegalArgumentException when the unit is not {@code null} and not supported, whatever the dates are
     */
    public static Double dateDif(Date startDate, Date endDate, String unitName) {
        if (unitName == null) {
            return null;
        }
        Unit unit = Unit.getUnit(unitName);
        if (unit == null) {
            throw new IllegalArgumentException("Unsupported unit '%s'".formatted(unitName));
        }
        DateInterval interval = DateInterval.between(startDate, endDate);
        return switch (unit) {
            case DAYS -> interval.toDays();
            case WEEKS -> interval.toWeeks(Scale.INT);
            case MONTHS -> interval.toMonths(Scale.INT);
            case YEARS -> interval.toYears(Scale.INT);
            case DAYS_EXCLUDE_MONTHS_AND_YEARS -> interval.toDaysExcludeYearsAndMonths();
            case MONTHS_EXCLUDE_YEARS -> interval.toMonthsExcludeYears(Scale.INT);
            case DAYS_EXCLUDE_YEARS -> interval.toDaysExcludeYears();
            // calculate fractional difference between dates
            case WEEKS_FRACTIONAL -> interval.toWeeks(Scale.FRAC);
            case MONTHS_FRACTIONAL -> interval.toMonths(Scale.FRAC);
            case YEARS_FRACTIONAL -> interval.toYears(Scale.FRAC);
            case MONTHS_FRACTIONAL_EXCLUDE_YEARS -> interval.toMonthsExcludeYears(Scale.FRAC);
        };
    }

    private static boolean isEmpty(String str) {
        return str == null || str.trim().isEmpty();
    }
}
