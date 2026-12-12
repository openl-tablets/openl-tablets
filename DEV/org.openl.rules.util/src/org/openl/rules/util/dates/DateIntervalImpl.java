package org.openl.rules.util.dates;

import static org.openl.rules.util.dates.CalendarWrapper.DAYS_IN_WEEK;
import static org.openl.rules.util.dates.CalendarWrapper.MONTH_IN_YEAR;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Calendar;
import java.util.Date;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

/**
 * Calculates difference between two dates. If {@code startDate > endDate} the result will be negative
 *
 * @author Vladyslav Pikus
 */
final class DateIntervalImpl extends DateInterval {

    static final DateInterval NULLABLE = new NullableInterval();

    private static final long MILLIS_IN_SECOND = 1000;
    private static final int NANOS_IN_MILLI = 1_000_000;
    private static final long MILLIS_IN_DAY = 24 * 60 * 60 * MILLIS_IN_SECOND;
    /** The start of 1583, the first year wholly of the calendar of today, in any time zone. */
    private static final long PLAIN_DATES_FROM = LocalDate.of(1583, 1, 2).toEpochDay() * MILLIS_IN_DAY;

    /** The earlier and the later date. Their calendars are made when a difference needs them. */
    private final @Nullable Date earlier;
    private final @Nullable Date later;
    private @Nullable CalendarWrapper startDate;
    private @Nullable CalendarWrapper endDate;
    private final boolean isNegative;
    /** The whole days between two dates that need no calendar to count them, or {@code null}. */
    private final @Nullable Integer plainDays;

    DateIntervalImpl(Date start, Date end) {
        this(start, end, start.after(end));
    }

    private DateIntervalImpl(Date start, Date end, boolean negative) {
        this.isNegative = negative;
        this.plainDays = negative ? plainDays(end.getTime(), start.getTime())
                : plainDays(start.getTime(), end.getTime());
        this.earlier = negative ? end : start;
        this.later = negative ? start : end;
    }

    private CalendarWrapper start() {
        var calendar = startDate;
        if (calendar == null) {
            calendar = new CalendarWrapper(Objects.requireNonNull(earlier));
            startDate = calendar;
        }
        return calendar;
    }

    private CalendarWrapper end() {
        var calendar = endDate;
        if (calendar == null) {
            calendar = new CalendarWrapper(Objects.requireNonNull(later));
            endDate = calendar;
        }
        return calendar;
    }

    /**
     * The whole days from the start to the end, counted without a calendar, or {@code null} when a calendar has to
     * count them: for a date before 1583, and when the time of the day of the start does not exist or comes twice on
     * one of the days around the end, as it does when the clocks change.
     *
     * <p>A day ends at the time of the day of the start, so the days are the days between the two dates, less one
     * when the end comes before that time.
     */
    static @Nullable Integer plainDays(long start, long end) {
        if (start < PLAIN_DATES_FROM) {
            return null;
        }
        var rules = ZoneId.systemDefault().getRules();
        var endOffset = rules.getOffset(Instant.ofEpochMilli(end));
        if (!rules.isFixedOffset()) {
            // No change of the clocks from three days before the end to two days after it
            var change = rules.nextTransition(Instant.ofEpochMilli(end - 3 * MILLIS_IN_DAY));
            if (change != null && change.getInstant().toEpochMilli() <= end + 2 * MILLIS_IN_DAY) {
                return null;
            }
        }
        var startTime = local(start, rules.getOffset(Instant.ofEpochMilli(start)));
        var endDay = local(end, endOffset).toLocalDate();
        var lastDay = LocalDateTime.of(endDay, startTime.toLocalTime());
        var lastDayStart = lastDay.toEpochSecond(endOffset) * MILLIS_IN_SECOND + lastDay.getNano() / NANOS_IN_MILLI;
        var days = endDay.toEpochDay() - startTime.toLocalDate().toEpochDay();
        return (int) (lastDayStart <= end ? days : days - 1);
    }

    private static LocalDateTime local(long millis, ZoneOffset offset) {
        return LocalDateTime.ofEpochSecond(Math.floorDiv(millis, MILLIS_IN_SECOND),
                (int) Math.floorMod(millis, MILLIS_IN_SECOND) * NANOS_IN_MILLI,
                offset);
    }

    DateIntervalImpl(Calendar start, Calendar end) {
        this(new CalendarWrapper(start), new CalendarWrapper(end), start.after(end));
    }

    private DateIntervalImpl(CalendarWrapper start, CalendarWrapper end, boolean negative) {
        this.startDate = negative ? end : start;
        this.endDate = negative ? start : end;
        this.isNegative = negative;
        this.plainDays = null;
        this.earlier = null;
        this.later = null;
    }

    @Override
    public Double toDays() {
        return toSignDouble(plainDays != null ? plainDays : calendarDays());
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
        int result = end().monthsDiff(start());
        if (Scale.INT == scale) {
            return toSignDouble(result);
        }

        double daysDif = end().daysDiffExcludeYearsAndMonths(start());
        int prevMonthL = getUncompleteMonthLength();
        return toSignDouble(result + daysDif / prevMonthL);
    }

    @Override
    public Double toYears(Scale scale) {
        int result = end().yearsDiff(start());
        if (Scale.INT == scale) {
            return toSignDouble(result);
        }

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
