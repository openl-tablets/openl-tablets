package org.openl.rules.operator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.SplittableRandom;
import java.util.TimeZone;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Days are added to a date the same way whether they are counted without a calendar or by one.
 *
 * @author Yury Molchan
 */
class DateArithmeticTest {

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
            var time = YEAR_2000 + random.nextLong(-30 * 365 * 48, 30 * 365 * 48) * HOUR / 2 + random.nextInt(1000);
            var days = random.nextInt(-800, 800);
            var later = Operators.plainDaysLater(time, days);
            if (later != null) {
                plain++;
                assertEquals(Operators.calendarDaysLater(new Date(time), days), new Date(later),
                        () -> Instant.ofEpochMilli(time) + " + " + days);
            }
            assertEquals(Operators.calendarDaysLater(new Date(time), days), Operators.add(new Date(time), days));
        }
        assertTrue(plain > 3900, "plain: " + plain);
    }

    @Test
    void aTimeTheClocksSkipIsLeftToTheCalendar() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
        var zoneId = ZoneId.of("America/New_York");
        // 02:30 does not exist on 8 March 2026 in New York
        var time = LocalDateTime.parse("2026-03-07T02:30:00").atZone(zoneId).toInstant().toEpochMilli();

        assertNull(Operators.plainDaysLater(time, 1));
        assertEquals(Operators.calendarDaysLater(new Date(time), 1), Operators.add(new Date(time), 1));
        assertEquals(LocalDateTime.parse("2026-03-09T02:30:00").atZone(zoneId).toInstant().toEpochMilli(),
                Operators.add(new Date(time), 2).getTime());
        assertEquals(LocalDateTime.parse("2026-03-06T02:30:00").atZone(zoneId).toInstant().toEpochMilli(),
                Operators.subtract(new Date(time), 1).getTime());
    }

    @Test
    void oldDatesAndNoDateAreLeftAsTheyWere() {
        var old = Instant.parse("1500-03-01T00:00:00Z").toEpochMilli();

        assertNull(Operators.plainDaysLater(old, 30));
        assertNull(Operators.plainDaysLater(YEAR_2000, -200_000));
        assertEquals(Operators.calendarDaysLater(new Date(old), 30), Operators.add(new Date(old), 30));
        assertNull(Operators.add((Date) null, 30));
    }

    @Test
    void aTimeZoneOfItsOwnRulesAddsTheDaysOfTheCalendar() {
        TimeZone.setDefault(new java.util.SimpleTimeZone(3_600_000, "Custom"));

        assertEquals(YEAR_2000 + 30 * 24 * HOUR, Operators.plainDaysLater(YEAR_2000, 30));
        assertEquals(Operators.calendarDaysLater(new Date(YEAR_2000), 30), Operators.add(new Date(YEAR_2000), 30));
    }

    @Test
    void datesBeforeTheFirstRulesOfATimeZoneAddTheDaysOfTheCalendar() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
        var old = Instant.parse("1854-06-27T18:06:31.999Z").toEpochMilli();

        assertEquals(Operators.calendarDaysLater(new Date(old), 3), Operators.add(new Date(old), 3));
        assertEquals(Operators.calendarDaysLater(new Date(old), 40_000), Operators.add(new Date(old), 40_000));
    }
}
