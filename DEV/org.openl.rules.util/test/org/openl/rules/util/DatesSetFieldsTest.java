package org.openl.rules.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Calendar;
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
 * A date with its day or its time set without a calendar is the date the calendar makes.
 *
 * @author Yury Molchan
 */
class DatesSetFieldsTest {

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
    @ValueSource(strings = {"UTC", "America/New_York", "Europe/Vilnius", "Australia/Lord_Howe", "America/Sao_Paulo"})
    void setDatesAndTimesAreTheOnesOfTheCalendar(String zoneId) {
        TimeZone.setDefault(TimeZone.getTimeZone(zoneId));
        var random = new SplittableRandom(zoneId.hashCode());
        var plain = 0;
        for (var i = 0; i < 4000; i++) {
            var date = new Date(random.nextLong(-300_000_000_000L, 2_200_000_000_000L));
            // Fields in their ranges and a step out of them
            var year = random.nextInt(1960, 2040);
            var month = random.nextInt(0, 14);
            var day = random.nextInt(0, 33);
            var hours = random.nextInt(0, 25);
            var minutes = random.nextInt(0, 61);
            var seconds = random.nextInt(0, 61);
            var dayFields = new int[]{Calendar.YEAR, year, Calendar.MONTH, month - 1, Calendar.DATE, day};
            var timeFields = new int[]{Calendar.HOUR_OF_DAY, hours, Calendar.MINUTE, minutes, Calendar.SECOND, seconds};

            assertEquals(Dates.calendarSet(date, dayFields), Dates.setDate(date, year, month, day));
            assertEquals(Dates.calendarSet(date, timeFields), Dates.setTime(date, hours, minutes, seconds));
            for (var fields : new int[][]{dayFields, timeFields}) {
                var time = Dates.plainSet(date.getTime(), fields);
                if (time != null) {
                    plain++;
                    assertEquals(Dates.calendarSet(date, fields), new Date(time));
                }
            }
            assertEquals(isLeapByCalendar(date), Dates.isLeap(date));
        }
        assertTrue(plain > 5000, "plain: " + plain);
    }

    @Test
    void aFieldTheCalendarCountsItsOwnWayIsLeftToIt() {
        var date = new Date(1_765_500_000_000L);

        assertNull(Dates.plainSet(date.getTime(), Calendar.DAY_OF_YEAR, 40));
        assertNull(Dates.plainSet(date.getTime(), Calendar.DATE, 31, Calendar.MONTH, 1));
        assertNull(Dates.setDate(date, 2026, 2, 31));
        assertNull(Dates.isLeap((Date) null));
    }

    private static boolean isLeapByCalendar(Date date) {
        var calendar = Calendar.getInstance();
        calendar.setTime(date);
        return java.time.Year.isLeap(calendar.get(Calendar.YEAR));
    }
}
