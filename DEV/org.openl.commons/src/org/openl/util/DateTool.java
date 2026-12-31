package org.openl.util;

import java.lang.reflect.Array;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.WeekFields;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

import org.jspecify.annotations.Nullable;

import org.openl.rules.util.Dates;
import org.openl.rules.util.dates.DateInterval;

public final class DateTool {

    private DateTool() {
        // Utility class
    }

    private static final int MONTHS_IN_YEAR = 12;
    private static final int QUARTERS_IN_YEAR = 4;
    private static final int MONTHS_IN_QUARTER = 3;

    /** Two OpenL dates denote the same millisecond, even when their Java types differ. */
    public static boolean sameInstant(@Nullable Object first, @Nullable Object second) {
        return first instanceof Date left && second instanceof Date right && left.getTime() == right.getTime();
    }

    /** Whether the declared element type is a date, including arrays of several dimensions. */
    public static boolean isDateArray(@Nullable Object value) {
        if (!(value instanceof Object[])) {
            return false;
        }
        var type = value.getClass().getComponentType();
        while (type.isArray()) {
            type = type.getComponentType();
        }
        return Date.class.isAssignableFrom(type);
    }

    /** A mixed Object array can hold dates even though its declared element type is not a date. */
    public static boolean hasDates(@Nullable Object value) {
        if (value instanceof Date || isDateArray(value)) {
            return true;
        }
        if (value instanceof Object[] array && array.getClass() == Object[].class) {
            for (var element : array) {
                if (element instanceof Date || isDateArray(element)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Copies stored dates without converting them to another type or changing other values in a mixed array. */
    public static @Nullable Object copyDates(@Nullable Object value) {
        if (value instanceof Date date) {
            return date.clone();
        }
        if (value instanceof Object[] array && hasDates(array)) {
            var result = (Object[]) Array.newInstance(array.getClass().getComponentType(), array.length);
            for (var i = 0; i < result.length; i++) {
                var element = array[i];
                result[i] = element instanceof Date || isDateArray(element) ? copyDates(element) : element;
            }
            return result;
        }
        return value;
    }

    public static Integer absMonth(Date d) {
        if (d == null) {
            return null;
        }
        return getYear(d) * MONTHS_IN_YEAR + getMonth(d);
    }

    public static Integer absQuarter(Date d) {
        if (d == null) {
            return null;
        }
        return getYear(d) * QUARTERS_IN_YEAR + getQuarter(d);
    }

    public static Integer dayDiff(Date endDate, Date startDate) {
        return castToInteger(DateInterval.between(startDate, endDate).toDays());
    }

    /**
     * A field of a date, as the calendar of the server counts it in the time zone of the server.
     *
     * <p>A date the Gregorian calendar counts is counted without a {@link Calendar}, which is costly to make, when
     * the locale of the server has the Gregorian calendar and no time zone of its own.
     */
    private static @Nullable Integer field(@Nullable Date d, int field) {
        if (d == null) {
            return null;
        }
        var time = d.getTime();
        // The local time: a custom time zone may be any number of days off
        var local = time + TimeZone.getDefault().getOffset(time);
        if (local < GREGORIAN_FROM || local >= GREGORIAN_TO || !GregorianLocale.isDefault()) {
            Calendar c = Calendar.getInstance();
            c.setTime(d);
            return c.get(field);
        }
        var millis = Math.floorMod(local, MILLIS_IN_DAY);
        var day = Math.floorDiv(local, MILLIS_IN_DAY);
        return switch (field) {
            case Calendar.YEAR -> LocalDate.ofEpochDay(day).getYear();
            case Calendar.MONTH -> LocalDate.ofEpochDay(day).getMonthValue() - 1;
            case Calendar.DAY_OF_MONTH -> LocalDate.ofEpochDay(day).getDayOfMonth();
            case Calendar.DAY_OF_YEAR -> LocalDate.ofEpochDay(day).getDayOfYear();
            // 1 January 1970 was a Thursday
            case Calendar.DAY_OF_WEEK -> Math.floorMod(day + Calendar.THURSDAY - 1, 7) + 1;
            case Calendar.HOUR_OF_DAY -> (int) (millis / MILLIS_IN_HOUR);
            case Calendar.HOUR -> (int) (millis / MILLIS_IN_HOUR % 12);
            case Calendar.AM_PM -> millis < MILLIS_IN_DAY / 2 ? Calendar.AM : Calendar.PM;
            case Calendar.MINUTE -> (int) (millis / MILLIS_IN_MINUTE % 60);
            case Calendar.SECOND -> (int) (millis / 1000 % 60);
            default -> throw new IllegalArgumentException("Unsupported field: " + field);
        };
    }

    private static final long MILLIS_IN_MINUTE = 60_000;
    private static final long MILLIS_IN_HOUR = 60 * MILLIS_IN_MINUTE;
    private static final long MILLIS_IN_DAY = 24 * MILLIS_IN_HOUR;
    /** The local time of the first year wholly of the Gregorian calendar, 1583: 1582 misses the days it skipped. */
    private static final long GREGORIAN_FROM = -12_212_553_600_000L;
    /** The local time of the year 10000. */
    private static final long GREGORIAN_TO = 253_402_300_800_000L;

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

    public static Integer dayOfWeek(Date d) {
        return field(d, Calendar.DAY_OF_WEEK);
    }

    public static Integer dayOfMonth(Date d) {
        return field(d, Calendar.DAY_OF_MONTH);
    }

    public static Integer dayOfYear(Date d) {
        return field(d, Calendar.DAY_OF_YEAR);
    }

    /**
     * Returns the week of the month of a date, counted by ISO-8601 whatever the locale of the server.
     * <p>
     * A week starts on Monday. The first week of a month is the first one with at least four days in that month. The
     * days of a month before its first week are in week 0.
     *
     * @return the week from 0 to 5, or {@code null} for an empty date
     */
    public static Integer weekOfMonth(Date d) {
        if (d == null) {
            return null;
        }
        var day = plainDay(d);
        return day != null ? day.get(WeekFields.ISO.weekOfMonth()) : isoWeeks(d).get(Calendar.WEEK_OF_MONTH);
    }

    /**
     * Returns the week of the year of a date, counted by ISO-8601 whatever the locale of the server.
     * <p>
     * A week starts on Monday. Week 1 is the week with the first Thursday of the year. So the last days of December can
     * be in week 1 of the next year, and the first days of January in week 52 or 53 of the previous year.
     *
     * @return the week from 1 to 53, or {@code null} for an empty date
     */
    public static Integer weekOfYear(Date d) {
        if (d == null) {
            return null;
        }
        var day = plainDay(d);
        return day != null ? day.get(WeekFields.ISO.weekOfWeekBasedYear()) : isoWeeks(d).get(Calendar.WEEK_OF_YEAR);
    }

    /**
     * The day of a date in the time zone of the server, counted without a {@link Calendar}, or {@code null} when the
     * calendar of the server has to count it: for a date out of the years 1583 to 9999, and when the locale of the
     * server has a calendar or a time zone of its own.
     */
    private static @Nullable LocalDate plainDay(Date d) {
        var time = d.getTime();
        var local = time + TimeZone.getDefault().getOffset(time);
        if (local < GREGORIAN_FROM || local >= GREGORIAN_TO || !GregorianLocale.isDefault()) {
            return null;
        }
        return LocalDate.ofEpochDay(Math.floorDiv(local, MILLIS_IN_DAY));
    }

    private static Calendar isoWeeks(Date d) {
        var c = Calendar.getInstance();
        c.setFirstDayOfWeek(Calendar.MONDAY);
        c.setMinimalDaysInFirstWeek(4);
        c.setTime(d);
        return c;
    }

    public static Date firstDateOfQuarter(int absQuarter) {
        var plain = isPlainQuarter(absQuarter) ? Dates.Date(absQuarter / QUARTERS_IN_YEAR,
                absQuarter % QUARTERS_IN_YEAR * MONTHS_IN_QUARTER + 1,
                1) : null;
        return plain != null ? plain : calendarFirstDateOfQuarter(absQuarter);
    }

    /** Whether the quarter is of a year whose dates are made without a calendar. */
    private static boolean isPlainQuarter(int absQuarter) {
        var year = absQuarter / QUARTERS_IN_YEAR;
        return year >= FIRST_PLAIN_YEAR && year < LAST_PLAIN_YEAR;
    }

    private static final int FIRST_PLAIN_YEAR = 1583;
    private static final int LAST_PLAIN_YEAR = 9998;

    static Date calendarFirstDateOfQuarter(int absQuarter) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.MILLISECOND, 0);
        c.set(absQuarter / QUARTERS_IN_YEAR, absQuarter % QUARTERS_IN_YEAR * MONTHS_IN_QUARTER, 1, 0, 0, 0);

        return c.getTime();
    }

    public static Date lastDateOfQuarter(int absQuarter) {
        Date plain = null;
        if (isPlainQuarter(absQuarter)) {
            var month = YearMonth.of(absQuarter / QUARTERS_IN_YEAR,
                    absQuarter % QUARTERS_IN_YEAR * MONTHS_IN_QUARTER + MONTHS_IN_QUARTER);
            // The calendar counts from the first day of the month, and keeps its hour when that day has no midnight
            var first = Dates.Date(month.getYear(), month.getMonthValue(), 1);
            if (first != null && isMidnight(first)) {
                plain = Dates.Date(month.getYear(), month.getMonthValue(), month.lengthOfMonth());
            }
        }
        return plain != null ? plain : calendarLastDateOfQuarter(absQuarter);
    }

    private static boolean isMidnight(Date d) {
        var time = d.getTime();
        return Math.floorMod(time + TimeZone.getDefault().getOffset(time), MILLIS_IN_DAY) == 0;
    }

    static Date calendarLastDateOfQuarter(int absQuarter) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.MILLISECOND, 0);
        c.set(absQuarter / QUARTERS_IN_YEAR, absQuarter % QUARTERS_IN_YEAR * MONTHS_IN_QUARTER + 2, 1, 0, 0, 0);

        var lastDay = calendarLastDayOfMonth(c.getTime());

        c.set(Calendar.DAY_OF_MONTH, lastDay);
        return c.getTime();
    }

    public static Integer lastDayOfMonth(Date d) {
        if (d == null) {
            return null;
        }
        var day = plainDay(d);
        return day != null ? day.lengthOfMonth() : calendarLastDayOfMonth(d);
    }

    static int calendarLastDayOfMonth(Date d) {
        Calendar c = Calendar.getInstance();
        c.setTime(d);
        return c.getActualMaximum(Calendar.DAY_OF_MONTH);
    }

    public static Integer monthDiff(Date endDate, Date startDate) {
        return castToInteger(DateInterval.between(startDate, endDate).toMonths(DateInterval.Scale.INT));
    }

    public static Integer yearDiff(Date endDate, Date startDate) {
        return castToInteger(DateInterval.between(startDate, endDate).toYears(DateInterval.Scale.INT));
    }

    public static Integer weekDiff(Date endDate, Date startDate) {
        return castToInteger(DateInterval.between(startDate, endDate).toWeeks(DateInterval.Scale.INT));
    }

    public static Integer quarter(Date d) {
        if (d == null) {
            return null;
        }
        return getQuarter(d);
    }

    private static int getQuarter(Date d) {
        return getMonth(d) / MONTHS_IN_QUARTER;
    }

    public static Integer second(Date d) {
        return field(d, Calendar.SECOND);
    }

    public static Integer minute(Date d) {
        return field(d, Calendar.MINUTE);
    }

    /**
     * @param d Date
     * @return hour from 0 to 12
     */
    public static Integer hour(Date d) {
        return field(d, Calendar.HOUR);
    }

    /**
     * @param d Date
     * @return hour from 0 to 24
     */
    public static Integer hourOfDay(Date d) {
        return field(d, Calendar.HOUR_OF_DAY);
    }

    public static Integer month(Date d) {
        if (d == null) {
            return null;
        }
        return getMonth(d) + 1;
    }

    private static int getMonth(Date d) {
        return field(d, Calendar.MONTH);
    }

    public static Integer year(Date d) {
        if (d == null) {
            return null;
        }
        return getYear(d);
    }

    private static int getYear(Date d) {
        return field(d, Calendar.YEAR);
    }

    public static String amPm(Date d) {
        if (d == null) {
            return null;
        }
        if (field(d, Calendar.AM_PM) == Calendar.AM) {
            return "AM";
        }
        return "PM";
    }

    private static Integer castToInteger(Double d) {
        return d == null ? null : d.intValue();
    }

}
