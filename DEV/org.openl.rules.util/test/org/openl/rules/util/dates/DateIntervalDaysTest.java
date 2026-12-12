package org.openl.rules.util.dates;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Date;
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
            var days = DateIntervalImpl.plainDays(start, end);
            if (days != null) {
                plain++;
                var byCalendar = new DateIntervalImpl(new Date(start), new Date(end)).calendarDays();
                assertEquals(byCalendar, days, () -> Instant.ofEpochMilli(start) + " .. " + Instant.ofEpochMilli(end));
            }
        }
        assertTrue(plain > 3800, "plain: " + plain);
    }

    @Test
    void daysAroundAChangeOfTheClocksAreLeftToTheCalendar() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
        var zoneId = ZoneId.of("America/New_York");
        // 02:30 does not exist on 8 March 2026 in New York
        var start = java.time.LocalDateTime.parse("2026-01-10T02:30:00").atZone(zoneId).toInstant().toEpochMilli();
        var end = java.time.LocalDateTime.parse("2026-03-08T12:00:00").atZone(zoneId).toInstant().toEpochMilli();

        assertNull(DateIntervalImpl.plainDays(start, end));
        assertEquals(57.0, DateInterval.between(new Date(start), new Date(end)).toDays());
        assertEquals(-57.0, DateInterval.between(new Date(end), new Date(start)).toDays());
    }

    @Test
    void oldDatesAreLeftToTheCalendar() {
        var start = Instant.parse("1500-03-01T00:00:00Z").toEpochMilli();

        assertNull(DateIntervalImpl.plainDays(start, YEAR_2000));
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
}
