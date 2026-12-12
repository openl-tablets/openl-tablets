package org.openl.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.SplittableRandom;
import java.util.TimeZone;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The weeks, the ends of months and the quarters counted without a calendar are the ones the calendar counts.
 *
 * @author Yury Molchan
 */
class DateToolPlainTest {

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
    @ValueSource(strings = {"UTC", "America/New_York", "Europe/Vilnius", "Australia/Lord_Howe", "Pacific/Apia"})
    void weeksAndEndsOfMonthsAreTheOnesOfTheCalendar(String zoneId) {
        TimeZone.setDefault(TimeZone.getTimeZone(zoneId));
        var random = new SplittableRandom(zoneId.hashCode());
        for (var i = 0; i < 5000; i++) {
            // From 1900 to 2100, and some dates before 1583
            var date = new Date(i % 50 == 0 ? random.nextLong(-20_000_000_000_000L, -12_000_000_000_000L)
                    : random.nextLong(-2_208_988_800_000L, 4_102_444_800_000L));
            var weeks = Calendar.getInstance();
            weeks.setFirstDayOfWeek(Calendar.MONDAY);
            weeks.setMinimalDaysInFirstWeek(4);
            weeks.setTime(date);

            assertEquals(weeks.get(Calendar.WEEK_OF_YEAR), DateTool.weekOfYear(date), date::toString);
            assertEquals(weeks.get(Calendar.WEEK_OF_MONTH), DateTool.weekOfMonth(date), date::toString);
            assertEquals(DateTool.calendarLastDayOfMonth(date), DateTool.lastDayOfMonth(date), date::toString);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"UTC", "America/New_York", "America/Sao_Paulo", "Asia/Beirut"})
    void theDatesOfAQuarterAreTheOnesOfTheCalendar(String zoneId) {
        TimeZone.setDefault(TimeZone.getTimeZone(zoneId));
        for (var absQuarter = 1900 * 4; absQuarter < 2100 * 4; absQuarter++) {
            assertEquals(DateTool.calendarFirstDateOfQuarter(absQuarter), DateTool.firstDateOfQuarter(absQuarter));
            assertEquals(DateTool.calendarLastDateOfQuarter(absQuarter), DateTool.lastDateOfQuarter(absQuarter));
        }
        for (var absQuarter : new int[]{-5, 0, 3, 1582 * 4, 1583 * 4, 9998 * 4 - 1, 9998 * 4, 12_000 * 4}) {
            assertEquals(DateTool.calendarFirstDateOfQuarter(absQuarter), DateTool.firstDateOfQuarter(absQuarter));
            assertEquals(DateTool.calendarLastDateOfQuarter(absQuarter), DateTool.lastDateOfQuarter(absQuarter));
        }
    }
}
