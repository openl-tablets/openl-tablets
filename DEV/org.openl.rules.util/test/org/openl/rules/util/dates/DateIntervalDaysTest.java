package org.openl.rules.util.dates;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.SplittableRandom;
import java.util.TimeZone;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The days between two dates are the same whether they are counted without a calendar or by one.
 *
 * @author Yury Molchan
 */
class DateIntervalDaysTest {

    private static final long HOUR = 3_600_000L;
    private static final long YEAR_2000 = Instant.parse("2000-01-01T00:00:00Z").toEpochMilli();

    private final TimeZone zone = TimeZone.getDefault();

    @AfterEach
    void restore() {
        TimeZone.setDefault(zone);
    }

    @ParameterizedTest
    @ValueSource(strings = {"UTC", "America/New_York", "Europe/Vilnius", "Australia/Lord_Howe", "Asia/Kolkata",
            "America/Sao_Paulo"})
    void plainDaysAreTheDaysOfTheCalendar(String zoneId) {
        TimeZone.setDefault(TimeZone.getTimeZone(zoneId));
        var random = new SplittableRandom(zoneId.hashCode());
        var plain = 0;
        for (var i = 0; i < 4000; i++) {
            // Dates of 60 years, the second one within three years of the first, at any half an hour of a day
            var start = YEAR_2000 + random.nextLong(-30 * 365 * 24, 30 * 365 * 24) * HOUR + random.nextInt(2) * HOUR / 2;
            var end = start + random.nextLong(0, 3 * 365 * 48) * HOUR / 2 + (i % 5 == 0 ? random.nextInt(1000) : 0);
            var interval = new DateIntervalImpl(new Date(start), new Date(end));
            assertEquals(interval.calendarMonths(), interval.wholeMonths(), () -> Instant.ofEpochMilli(start) + " .. "
                    + Instant.ofEpochMilli(end));
            assertEquals(interval.calendarYears(), interval.wholeYears(), () -> Instant.ofEpochMilli(start) + " .. "
                    + Instant.ofEpochMilli(end));
            var days = DateIntervalImpl.plainDays(TimeZone.getDefault(), start, end);
            if (days != null) {
                plain++;
                var byCalendar = new DateIntervalImpl(new Date(start), new Date(end)).calendarDays();
                assertEquals(byCalendar, days, () -> Instant.ofEpochMilli(start) + " .. " + Instant.ofEpochMilli(end));
            }
        }
        assertTrue(plain > 3800, "plain: " + plain);
    }

    @Test
    void anIntervalOfCalendarsOfAnotherSystemIsThatOfTheirMoments() {
        var japanese = Locale.forLanguageTag("ja-JP-u-ca-japanese");
        var start = Calendar.getInstance(TimeZone.getTimeZone("UTC"), japanese);
        start.setTimeInMillis(YEAR_2000);
        var end = Calendar.getInstance(TimeZone.getTimeZone("UTC"), japanese);
        end.setTimeInMillis(YEAR_2000 + 400 * 24 * HOUR);
        assertFalse(start instanceof GregorianCalendar);

        var interval = DateInterval.between(start, end);

        assertEquals(400.0, interval.toDays());
        assertEquals(13.0, interval.toMonths(DateInterval.Scale.INT));
        assertEquals(1.0, interval.toYears(DateInterval.Scale.INT));
        assertEquals(-400.0, DateInterval.between(end, start).toDays());
        assertNull(DateInterval.between((Calendar) null, end).toDays());
    }

    @Test
    void daysAroundAChangeOfTheClocksAreLeftToTheCalendar() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
        var zoneId = ZoneId.of("America/New_York");
        // 02:30 does not exist on 8 March 2026 in New York
        var start = java.time.LocalDateTime.parse("2026-01-10T02:30:00").atZone(zoneId).toInstant().toEpochMilli();
        var end = java.time.LocalDateTime.parse("2026-03-08T12:00:00").atZone(zoneId).toInstant().toEpochMilli();

        assertNull(DateIntervalImpl.plainDays(TimeZone.getDefault(), start, end));
        assertEquals(57.0, DateInterval.between(new Date(start), new Date(end)).toDays());
        assertEquals(-57.0, DateInterval.between(new Date(end), new Date(start)).toDays());
    }

    @Test
    void countsWholeMonthsAndYears() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"));
        // 31 January 2024 in Tokyo, though 30 January in UTC
        var start = new Date(Instant.parse("2024-01-30T16:00:00Z").toEpochMilli());
        var end = new Date(Instant.parse("2026-01-30T14:00:00Z").toEpochMilli());
        var nextDay = new Date(Instant.parse("2026-01-30T15:00:00Z").toEpochMilli());

        assertEquals(23.0, DateInterval.between(start, end).toMonths(DateInterval.Scale.INT));
        assertEquals(1.0, DateInterval.between(start, end).toYears(DateInterval.Scale.INT));
        assertEquals(24.0, DateInterval.between(start, nextDay).toMonths(DateInterval.Scale.INT));
        assertEquals(2.0, DateInterval.between(start, nextDay).toYears(DateInterval.Scale.INT));
        assertEquals(-2.0, DateInterval.between(nextDay, start).toYears(DateInterval.Scale.INT));

        var old = new Date(Instant.parse("1500-03-01T00:00:00Z").toEpochMilli());
        assertEquals(500.0, DateInterval.between(old, new Date(YEAR_2000 + 100 * 24 * HOUR)).toYears(DateInterval.Scale.INT));
    }

    @Test
    void oldDatesAreLeftToTheCalendar() {
        var start = Instant.parse("1500-03-01T00:00:00Z").toEpochMilli();

        assertNull(DateIntervalImpl.plainDays(TimeZone.getDefault(), start, YEAR_2000));
    }

    @Test
    void countsWholeDaysOfTwoDates() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Vilnius"));
        var start = new Date(YEAR_2000);
        assertEquals(0.0, DateInterval.between(start, start).toDays());
        assertEquals(0.0, DateInterval.between(start, new Date(YEAR_2000 + 24 * HOUR - 1)).toDays());
        assertEquals(1.0, DateInterval.between(start, new Date(YEAR_2000 + 24 * HOUR)).toDays());
        assertEquals(-366.0, DateInterval.between(new Date(YEAR_2000 + 366 * 24 * HOUR), start).toDays());
    }

    @Test
    void aTimeZoneOfItsOwnClockChangesIsLeftToTheCalendar() {
        // The clocks go an hour forward at 02:00 and back at 04:00 of the same day
        var custom = new java.util.SimpleTimeZone(0, "Custom", 2, 8, 0, 2 * (int) HOUR, 2, 8, 0, 4 * (int) HOUR);
        TimeZone.setDefault(custom);
        var interval = new DateIntervalImpl(new Date(YEAR_2000), new Date(YEAR_2000 + 400 * 24 * HOUR));

        assertNull(DateIntervalImpl.plainDays(custom, YEAR_2000, YEAR_2000 + 400 * 24 * HOUR));
        assertEquals(interval.calendarDays(), interval.toDays().intValue());
    }

    @Test
    void aTimeZoneOfItsOwnRulesIsCountedByItsOffsets() {
        TimeZone.setDefault(new java.util.SimpleTimeZone((int) HOUR, "Custom"));
        var start = new Date(YEAR_2000);
        var end = new Date(YEAR_2000 + 400 * 24 * HOUR);
        var interval = new DateIntervalImpl(start, end);

        assertEquals(400.0, interval.toDays());
        assertEquals(interval.calendarDays(), interval.toDays().intValue());
        assertEquals(interval.calendarMonths(), interval.wholeMonths());
        assertEquals(1.0, DateInterval.between(start, end).toYears(DateInterval.Scale.INT));
    }

    @Test
    void keepsTheDatesAndTheTimeZoneItWasMadeWith() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        var start = new Date(Instant.parse("2026-01-01T17:00:00Z").toEpochMilli());
        var end = new Date(Instant.parse("2026-03-10T16:00:00Z").toEpochMilli());
        var interval = DateInterval.between(start, end);

        start.setTime(end.getTime() + 24 * HOUR);
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));

        assertEquals(67.0, interval.toDays());
        assertEquals(67.0 / 7, interval.toWeeks(DateInterval.Scale.FRAC));
        assertEquals(2.0, interval.toMonths(DateInterval.Scale.INT));
    }

    @Test
    void datesBeforeTheFirstRulesOfATimeZoneAreCountedAsTheCalendarCountsThem() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
        var start = Instant.parse("1854-06-27T18:06:31.999Z").toEpochMilli();
        var end = Instant.parse("1854-06-30T18:06:32Z").toEpochMilli();
        var interval = new DateIntervalImpl(new Date(start), new Date(end));

        assertEquals(interval.calendarDays(), interval.toDays().intValue());
        assertEquals(interval.calendarMonths(), interval.wholeMonths());
    }

    @Test
    void theLastDatesAreLeftToTheCalendar() {
        TimeZone.setDefault(TimeZone.getTimeZone("GMT+01:00"));
        var interval = new DateIntervalImpl(new Date(Long.MAX_VALUE - 24 * HOUR), new Date(Long.MAX_VALUE));

        assertNull(DateIntervalImpl.plainDays(TimeZone.getDefault(), Long.MAX_VALUE - 24 * HOUR, Long.MAX_VALUE));
        assertEquals(interval.calendarMonths(), interval.wholeMonths());
        assertEquals(interval.calendarYears(), interval.wholeYears());
    }
}
