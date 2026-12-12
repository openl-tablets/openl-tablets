package org.openl.rules.util;

import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

import org.jspecify.annotations.Nullable;

import org.openl.rules.annotations.Pure;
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
@Pure
public final class Dates {

    private static final DatePattern US = DatePattern.of(DatePattern.DEFAULT);
    static final DatePattern ISO = DatePattern.of("yyyy-MM-dd");
    private static final DatePattern SHORT_US = DatePattern.of("MM/dd/yy");

    private Dates() {
        // Utility class
    }

    /**
     * Creates Date object using human numbers for the year and the month. Also validates correctness of the date.
     *
     * @see DatePattern
     */
    // Date() is a rule function; renaming it breaks the rules that call it.
    @SuppressWarnings("java:S100")
    public static Date Date(int year, int month, int day) {
        return Date(year, month, day, 0, 0, 0, 0);
    }

    /**
     * Creates Date object with hours,and minutes. Also validates correctness of the date.
     *
     * @see DatePattern
     */
    // Date() is a rule function; renaming it breaks the rules that call it.
    @SuppressWarnings("java:S100")
    public static Date Date(int year, int month, int day, int hours, int minutes) {
        return Date(year, month, day, hours, minutes, 0, 0);
    }

    /**
     * Creates Date object with hours, minutes and seconds. Also validates correctness of the date.
     *
     * @see DatePattern
     */
    // Date() is a rule function; renaming it breaks the rules that call it.
    @SuppressWarnings("java:S100")
    public static Date Date(int year, int month, int day, int hours, int minutes, int seconds) {
        return Date(year, month, day, hours, minutes, seconds, 0);
    }

    /**
     * Creates Date object with hours, minutes, seconds and milliseconds. Also validates correctness of the date.
     *
     * @see DatePattern
     */
    // Date() is a rule function; renaming it breaks the rules that call it.
    @SuppressWarnings("java:S100")
    public static Date Date(int year, int month, int day, int hours, int minutes, int seconds, int milliseconds) {
        var plain = plainTime(year, month, day, hours, minutes, seconds, milliseconds);
        return plain != null ? new Date(plain) : calendarDate(year, month, day, hours, minutes, seconds, milliseconds);
    }

    /** The date of the fields as the calendar of the server makes it, or {@code null} when they make no date. */
    static @Nullable Date calendarDate(int year, int month, int day, int hours, int minutes, int seconds, int millis) {
        Calendar calendar = Calendar.getInstance();
        calendar.set(year, month - 1, day, hours, minutes, seconds);
        calendar.set(Calendar.MILLISECOND, millis);
        return timeOf(calendar);
    }

    private static final int FIRST_PLAIN_YEAR = 1583;
    private static final int LAST_PLAIN_YEAR = 9998;
    private static final long MILLIS_IN_SECOND = 1000;
    private static final long MILLIS_IN_DAY = 24 * 60 * 60 * MILLIS_IN_SECOND;

    /**
     * The time of the fields in the time zone of the server, made without a calendar.
     *
     * <p>It is {@code null} when a calendar has to make or to refuse the date: for fields out of their ranges, for a
     * year before 1583, within a day of a change of the clocks, and when the locale of the server has a
     * calendar or a time zone of its own.
     */
    static @Nullable Long plainTime(int year, int month, int day, int hours, int minutes, int seconds, int millis) {
        if (year < FIRST_PLAIN_YEAR || year > LAST_PLAIN_YEAR || !isDayOfYear(year, month, day)
                || !isTimeOfDay(hours, minutes, seconds, millis) || !GregorianLocale.isDefault()) {
            return null;
        }
        var local = LocalDate.of(year, month, day).toEpochDay() * MILLIS_IN_DAY
                + ((hours * 60L + minutes) * 60 + seconds) * MILLIS_IN_SECOND + millis;
        var zone = TimeZone.getDefault();
        var offset = zone.getOffset(local - zone.getRawOffset());
        var time = local - offset;
        for (var around = -1; around <= 1; around++) {
            if (zone.getOffset(time + around * MILLIS_IN_DAY) != offset) {
                return null;
            }
        }
        return time;
    }

    private static boolean isDayOfYear(int year, int month, int day) {
        return month >= 1 && month <= 12 && day >= 1 && day <= YearMonth.of(year, month).lengthOfMonth();
    }

    private static boolean isTimeOfDay(int hours, int minutes, int seconds, int millis) {
        return hours >= 0 && hours < 24 && minutes >= 0 && minutes < 60 && seconds >= 0 && seconds < 60 && millis >= 0
                && millis < MILLIS_IN_SECOND;
    }

    /** Whether the locale of the server counts dates as the Gregorian calendar in the time zone of the server. */
    private record GregorianLocale(Locale locale, boolean gregorian) {

        private static volatile GregorianLocale last = of(Locale.getDefault(Locale.Category.FORMAT));

        static boolean isDefault() {
            var locale = Locale.getDefault(Locale.Category.FORMAT);
            var known = last;
            if (!known.locale.equals(locale)) {
                known = of(locale);
                last = known;
            }
            return known.gregorian;
        }

        private static GregorianLocale of(Locale locale) {
            var gregorian = "gregory".equals(Calendar.getInstance(locale).getCalendarType())
                    && locale.getUnicodeLocaleType("tz") == null;
            return new GregorianLocale(locale, gregorian);
        }
    }

    /**
     * Converts a date to a string using a default pattern. The default pattern is system and setting dependent.
     */
    public static String toString(Date date) {
        return date == null ? null : US.format(date);
    }

    /**
     * Converts a date to a string using a pattern.
     *
     * @see DatePattern
     */
    public static @Nullable String toString(@Nullable Date date, @Nullable DatePattern pattern) {
        if (date == null) {
            return null;
        }
        return (pattern == null ? US : pattern).format(date);
    }

    /**
     * Converts a date to a string using the {@code MM/dd/yyyy} pattern. The same as {@link #toString(Date)}.
     */
    public static @Nullable String format(@Nullable Date date) {
        return toString(date);
    }

    /**
     * Converts a date to a string using a pattern. The same as {@link #toString(Date, DatePattern)}.
     *
     * @see DatePattern
     */
    public static @Nullable String format(@Nullable Date date, @Nullable DatePattern pattern) {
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
        // The ISO form needs its dashes
        var isoDate = str != null && str.indexOf('-') >= 0 ? toDate(str, ISO) : null;
        return isoDate != null ? isoDate : toDate(str, SHORT_US);
    }

    /**
     * Converts a string to a date using a pattern.
     * <p>
     * The whole string must match the pattern: more text after the date gives {@code null}. Blanks around the date
     * are ignored. An empty or blank pattern reads the same forms as {@link #toDate(String)}.
     *
     * @return the date, or {@code null} for a blank string or a string that does not match the pattern
     * @see DatePattern
     */
    public static @Nullable Date toDate(@Nullable String str, @Nullable DatePattern pattern) {
        if (pattern == null || pattern.isBlank()) {
            return toDate(str);
        }
        return str == null || str.isBlank() ? null : pattern.parse(str.strip());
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
        var plain = plainSet(date.getTime(), fieldsAndValues);
        return plain != null ? new Date(plain) : calendarSet(date, fieldsAndValues);
    }

    /**
     * The time of a date with some of its fields set, made without a calendar, or {@code null} when a calendar has
     * to make or to refuse it, as {@link #plainTime} tells.
     */
    static @Nullable Long plainSet(long time, int... fieldsAndValues) {
        var local = time + TimeZone.getDefault().getOffset(time);
        var day = LocalDate.ofEpochDay(Math.floorDiv(local, MILLIS_IN_DAY));
        var millis = Math.floorMod(local, MILLIS_IN_DAY);
        var fields = new int[]{day.getYear(),
                day.getMonthValue(),
                day.getDayOfMonth(),
                (int) (millis / 3_600_000),
                (int) (millis / 60_000 % 60),
                (int) (millis / MILLIS_IN_SECOND % 60),
                (int) (millis % MILLIS_IN_SECOND)};
        for (var i = 0; i < fieldsAndValues.length; i += 2) {
            var value = fieldsAndValues[i + 1];
            switch (fieldsAndValues[i]) {
                case Calendar.YEAR -> fields[0] = value;
                case Calendar.MONTH -> fields[1] = value + 1;
                case Calendar.DATE -> fields[2] = value;
                case Calendar.HOUR_OF_DAY -> fields[3] = value;
                case Calendar.MINUTE -> fields[4] = value;
                case Calendar.SECOND -> fields[5] = value;
                case Calendar.MILLISECOND -> fields[6] = value;
                default -> {
                    return null;
                }
            }
        }
        return plainTime(fields[0], fields[1], fields[2], fields[3], fields[4], fields[5], fields[6]);
    }

    /** A date with some of its fields set, as the calendar of the server makes it. */
    static @Nullable Date calendarSet(Date date, int... fieldsAndValues) {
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
        var time = date.getTime();
        var year = LocalDate.ofEpochDay(Math.floorDiv(time + TimeZone.getDefault().getOffset(time), MILLIS_IN_DAY))
                .getYear();
        if (year >= FIRST_PLAIN_YEAR && year <= LAST_PLAIN_YEAR && GregorianLocale.isDefault()) {
            return Year.isLeap(year);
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
}
