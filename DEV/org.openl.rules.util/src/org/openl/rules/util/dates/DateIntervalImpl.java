package org.openl.rules.util.dates;

import static org.openl.rules.util.dates.CalendarWrapper.DAYS_IN_WEEK;
import static org.openl.rules.util.dates.CalendarWrapper.MONTH_IN_YEAR;

import java.time.LocalDate;
import java.time.Month;
import java.util.Calendar;
import java.util.Date;
import java.util.Objects;
import java.util.SimpleTimeZone;
import java.util.TimeZone;

import org.jspecify.annotations.Nullable;

/**
 * Calculates difference between two dates. If {@code startDate > endDate} the result will be negative
 *
 * @author Vladyslav Pikus
 */
final class DateIntervalImpl extends DateInterval {

    static final DateInterval NULLABLE = new NullableInterval();

    private static final long MILLIS_IN_DAY = 24 * 60 * 60 * 1000L;
    /** The start of 1583, the first year wholly of the calendar of today, in any time zone. */
    private static final long PLAIN_DATES_FROM = LocalDate.of(1583, Month.JANUARY, 2).toEpochDay() * MILLIS_IN_DAY;
    /** The end of the year 9998, in any time zone. */
    private static final long PLAIN_DATES_TO = LocalDate.of(9998, Month.DECEMBER, 31).toEpochDay() * MILLIS_IN_DAY;

    /** The earlier and the later time. Their calendars are made when a difference needs them. */
    private final long earlier;
    private final long later;
    /** The time zone of the server when the interval was made, or {@code null} for an interval of calendars. */
    private final @Nullable TimeZone zone;
    private @Nullable CalendarWrapper startDate;
    private @Nullable CalendarWrapper endDate;
    private final boolean isNegative;

    DateIntervalImpl(Date start, Date end) {
        this(start.getTime(), end.getTime());
    }

    private DateIntervalImpl(long start, long end) {
        this.isNegative = start > end;
        this.earlier = Math.min(start, end);
        this.later = Math.max(start, end);
        this.zone = TimeZone.getDefault();
    }

    private CalendarWrapper start() {
        var calendar = startDate;
        if (calendar == null) {
            calendar = new CalendarWrapper(earlier, Objects.requireNonNull(zone));
            startDate = calendar;
        }
        return calendar;
    }

    private CalendarWrapper end() {
        var calendar = endDate;
        if (calendar == null) {
            calendar = new CalendarWrapper(later, Objects.requireNonNull(zone));
            endDate = calendar;
        }
        return calendar;
    }

    /**
     * The whole days from the start to the end, counted without a calendar, or {@code null} when a calendar has to
     * count them: for a date before 1583 or past the year 9998, when the clocks change within a few days of the
     * end, where the time of the day of the start may not exist or may come twice, and for a time zone of its own
     * rules that changes the clocks, as it may do so twice within a day.
     *
     * <p>A day ends at the time of the day of the start, so the days are the days between the two dates, less one
     * when the end comes before that time.
     */
    static @Nullable Integer plainDays(TimeZone zone, long start, long end) {
        var ownClockChanges = zone instanceof SimpleTimeZone && zone.useDaylightTime();
        if (start < PLAIN_DATES_FROM || end >= PLAIN_DATES_TO || ownClockChanges) {
            return null;
        }
        var endOffset = zone.getOffset(end);
        for (var around = -3; around <= 2; around++) {
            if (zone.getOffset(end + around * MILLIS_IN_DAY) != endOffset) {
                return null;
            }
        }
        var startLocal = start + zone.getOffset(start);
        var endDay = Math.floorDiv(end + endOffset, MILLIS_IN_DAY);
        var lastDayStart = endDay * MILLIS_IN_DAY + Math.floorMod(startLocal, MILLIS_IN_DAY) - endOffset;
        var days = endDay - Math.floorDiv(startLocal, MILLIS_IN_DAY);
        return (int) (lastDayStart <= end ? days : days - 1);
    }

    DateIntervalImpl(Calendar start, Calendar end) {
        this(new CalendarWrapper(start), new CalendarWrapper(end), start.after(end));
    }

    private DateIntervalImpl(CalendarWrapper start, CalendarWrapper end, boolean negative) {
        this.startDate = negative ? end : start;
        this.endDate = negative ? start : end;
        this.isNegative = negative;
        this.earlier = 0;
        this.later = 0;
        this.zone = null;
    }

    @Override
    public Double toDays() {
        var plainDays = zone == null ? null : plainDays(zone, earlier, later);
        return toSignDouble(plainDays != null ? plainDays : calendarDays());
    }

    /** The whole months from the start to the end: a month is whole on the day of the month of the start. */
    int wholeMonths() {
        var from = plainDate(earlier);
        var to = plainDate(later);
        if (from == null || to == null) {
            return calendarMonths();
        }
        var months = to.getMonthValue() - from.getMonthValue() + MONTH_IN_YEAR * (to.getYear() - from.getYear());
        return from.getDayOfMonth() > to.getDayOfMonth() ? months - 1 : months;
    }

    /** The whole years from the start to the end: a year is whole on the day and the month of the start. */
    int wholeYears() {
        var from = plainDate(earlier);
        var to = plainDate(later);
        if (from == null || to == null) {
            return calendarYears();
        }
        var years = to.getYear() - from.getYear();
        var whole = to.getMonthValue() > from.getMonthValue()
                || to.getMonthValue() == from.getMonthValue() && to.getDayOfMonth() >= from.getDayOfMonth();
        return whole ? years : years - 1;
    }

    int calendarMonths() {
        return end().monthsDiff(start());
    }

    int calendarYears() {
        return end().yearsDiff(start());
    }

    /**
     * The day of a time in the time zone of the interval, read without a calendar, or {@code null} for a date
     * before 1583 or past the year 9998, and for an interval of calendars.
     */
    private @Nullable LocalDate plainDate(long time) {
        if (zone == null || time < PLAIN_DATES_FROM || time >= PLAIN_DATES_TO) {
            return null;
        }
        return LocalDate.ofEpochDay(Math.floorDiv(time + zone.getOffset(time), MILLIS_IN_DAY));
    }

    /** The whole days from the start to the end, counted by the calendar. */
    int calendarDays() {
        return end().daysDiff(start());
    }

    @Override
    public Double toWeeks(Scale scale) {
        double result = (double) end().daysDiff(start()) / DAYS_IN_WEEK;
        if (Scale.FRAC == scale) {
            return toSignDouble(result);
        }
        return toSignAndRemoveFraction(result);
    }

    @Override
    public Double toMonths(Scale scale) {
        if (Scale.INT == scale) {
            return toSignDouble(wholeMonths());
        }
        int result = end().monthsDiff(start());

        double daysDif = end().daysDiffExcludeYearsAndMonths(start());
        int prevMonthL = getUncompleteMonthLength();
        return toSignDouble(result + daysDif / prevMonthL);
    }

    @Override
    public Double toYears(Scale scale) {
        if (Scale.INT == scale) {
            return toSignDouble(wholeYears());
        }
        int result = end().yearsDiff(start());

        double daysDif = end().daysDiffExcludeYears(start());
        int yearLen = end().lastYearLength(start());
        return toSignDouble(result + daysDif / yearLen);
    }

    @Override
    public Double toDaysExcludeYearsAndMonths() {
        int result = end().daysDiffExcludeYearsAndMonths(start());
        return toSignDouble(result);
    }

    @Override
    public Double toDaysExcludeYears() {
        int result = end().daysDiffExcludeYears(start());
        return toSignDouble(result);
    }

    @Override
    public Double toMonthsExcludeYears(Scale scale) {
        int result = end().monthsDiff(start()) % MONTH_IN_YEAR;
        if (Scale.INT == scale) {
            return toSignDouble(result);
        }

        double daysDif = end().daysDiffExcludeYearsAndMonths(start());
        int prevMonthL = getUncompleteMonthLength();
        return toSignDouble(result + daysDif / prevMonthL);
    }

    /**
     * Adds a sign if it is necessary
     *
     * @param d target double
     * @return signed double
     */
    private double toSignDouble(double d) {
        if (d == 0.0d) {
            return d;
        }
        return isNegative ? (-1 * d) : d;
    }

    /**
     * Removes fractional part from double and add a sign if it is necessary
     *
     * @param d target double
     * @return signed double without fractional part
     */
    private double toSignAndRemoveFraction(double d) {
        return (int) toSignDouble(d);
    }

    private int getUncompleteMonthLength() {
        if (start().getDay() <= end().getDay()) {
            return end().getActualMonthLength();
        }
        return end().getPrevMonthLength();
    }

}
