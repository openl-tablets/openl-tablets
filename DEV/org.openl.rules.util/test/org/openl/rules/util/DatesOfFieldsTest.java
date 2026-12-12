package org.openl.rules.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Date;
import java.util.Locale;
import java.util.SplittableRandom;
import java.util.TimeZone;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A date is made of its fields the same way without a calendar as by one.
 *
 * @author Yury Molchan
 */
class DatesOfFieldsTest {

    private final TimeZone zone = TimeZone.getDefault();
    private final Locale locale = Locale.getDefault(Locale.Category.FORMAT);

    @BeforeEach
    void useTheCalendarOfToday() {
        Locale.setDefault(Locale.Category.FORMAT, Locale.US);
    }

    @AfterEach
    void restore() {
        TimeZone.setDefault(zone);
        Locale.setDefault(Locale.Category.FORMAT, locale);
    }

    @ParameterizedTest
    @ValueSource(strings = {"UTC", "America/New_York", "Europe/Vilnius", "Australia/Lord_Howe", "Asia/Kolkata",
            "America/Sao_Paulo"})
    void plainDatesAreTheDatesOfTheCalendar(String zoneId) {
        TimeZone.setDefault(TimeZone.getTimeZone(zoneId));
        var random = new SplittableRandom(zoneId.hashCode());
        var plain = 0;
        for (var i = 0; i < 4000; i++) {
            // Fields in their ranges and a step out of them
            var year = random.nextInt(1960, 2040);
            var month = random.nextInt(0, 14);
            var day = random.nextInt(0, 33);
            var hours = random.nextInt(0, 25);
            var minutes = random.nextInt(0, 61);
            var seconds = random.nextInt(0, 61);
            var millis = random.nextInt(0, 1001);
            var byCalendar = Dates.calendarDate(year, month, day, hours, minutes, seconds, millis);
            var time = Dates.plainTime(year, month, day, hours, minutes, seconds, millis);
            if (time != null) {
                plain++;
                assertEquals(byCalendar, new Date(time));
            }
            assertEquals(byCalendar, Dates.Date(year, month, day, hours, minutes, seconds, millis));
        }
        assertTrue(plain > 2500, "plain: " + plain);
    }

    @Test
    void fieldsThatMakeNoDateAreLeftToTheCalendar() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
        assertNotNull(Dates.plainTime(2026, 3, 5, 1, 30, 0, 0));
        // 02:30 does not exist on 8 March 2026 in New York, and 01:30 comes twice on 1 November
        assertNull(Dates.plainTime(2026, 3, 8, 2, 30, 0, 0));
        assertNull(Dates.plainTime(2026, 11, 1, 1, 30, 0, 0));
        assertNull(Dates.plainTime(2026, 2, 29, 0, 0, 0, 0));
        assertNull(Dates.plainTime(1500, 2, 1, 0, 0, 0, 0));
        assertNull(Dates.Date(2026, 2, 29));
        assertEquals(Dates.calendarDate(2026, 3, 8, 2, 30, 0, 0), Dates.Date(2026, 3, 8, 2, 30, 0));
        assertEquals(Dates.calendarDate(2026, 11, 1, 1, 30, 0, 0), Dates.Date(2026, 11, 1, 1, 30, 0));
    }

    @Test
    void aLocaleOfAnotherCalendarKeepsItsCalendar() {
        Locale.setDefault(Locale.Category.FORMAT, Locale.forLanguageTag("th-TH-u-ca-buddhist"));

        assertNull(Dates.plainTime(2569, 12, 12, 0, 0, 0, 0));
        assertEquals(Dates.calendarDate(2569, 12, 12, 0, 0, 0, 0), Dates.Date(2569, 12, 12));
    }

    @Test
    void aTimeZoneOfItsOwnRulesMakesTheDateOfTheCalendar() {
        TimeZone.setDefault(new java.util.SimpleTimeZone(3_600_000, "Custom"));

        assertNotNull(Dates.plainTime(2026, 12, 12, 10, 15, 0, 0));
        assertEquals(Dates.calendarDate(2026, 12, 12, 10, 15, 0, 0), Dates.Date(2026, 12, 12, 10, 15));
        assertEquals(Dates.calendarDate(1854, 6, 27, 0, 0, 0, 0), Dates.Date(1854, 6, 27));
    }
}
