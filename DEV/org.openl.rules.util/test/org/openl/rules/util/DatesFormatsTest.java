package org.openl.rules.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * A pattern used again reads and writes dates as it did the first time, in the time zone of the server of the moment.
 *
 * @author Yury Molchan
 */
class DatesFormatsTest {

    private final TimeZone serverZone = TimeZone.getDefault();

    @AfterEach
    void restore() {
        TimeZone.setDefault(serverZone);
    }

    @Test
    void followsTheTimeZoneOfTheServer() {
        var instant = new Date(Instant.parse("2026-12-12T10:15:00Z").toEpochMilli());
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        assertEquals("2026-12-12 10:15", Dates.toString(instant, DatePattern.of("yyyy-MM-dd HH:mm")));
        assertEquals(instant, Dates.toDate("2026-12-12 10:15", DatePattern.of("yyyy-MM-dd HH:mm")));

        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"));
        assertEquals("2026-12-12 19:15", Dates.toString(instant, DatePattern.of("yyyy-MM-dd HH:mm")));
        assertEquals(instant, Dates.toDate("2026-12-12 19:15", DatePattern.of("yyyy-MM-dd HH:mm")));
    }

    @Test
    void readsYearsOfTwoDigitsAroundTheCurrentDate() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        var thisYear = LocalDate.now(ZoneId.of("UTC")).getYear();
        for (var i = 0; i < 3; i++) {
            assertEquals(thisYear, year(Dates.toDate("01/02/" + String.format("%02d", thisYear % 100))));
            assertEquals(thisYear + 19, year(Dates.toDate("01/02/" + String.format("%02d", (thisYear + 19) % 100))));
            assertEquals(thisYear - 79, year(Dates.toDate("01/02/" + String.format("%02d", (thisYear - 79) % 100))));
        }
    }

    @Test
    void tellsAPatternOfAShortYear() {
        for (var pattern : new String[]{"yy", "y-MM-dd", "YY", "YYYYyy", "yyyyY", "yyYYYY", "'yyyy 'yy", "''yy"}) {
            assertTrue(DatePattern.of(pattern).isShortYear(), pattern);
        }
        for (var pattern : new String[]{"", "MM/dd/yyyy", "YYYY-ww", "yyyyYYYY", "'yy'yyyy", "yyy", "'y''y' yyyy"}) {
            assertFalse(DatePattern.of(pattern).isShortYear(), pattern);
        }
    }

    @Test
    void readsYearsOfTwoDigitsByEveryPatternOfAShortYear() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        var past = LocalDate.now(ZoneId.of("UTC")).getYear() - 79;
        var digits = String.format("%02d", past % 100);
        for (var pattern : new String[]{"yy-MM-dd", "y-MM-dd", "'yyyy 'yy-MM-dd", "yy'-'MM'-'dd"}) {
            var text = pattern.startsWith("'yyyy") ? "yyyy " + digits + "-01-02" : digits + "-01-02";
            for (var i = 0; i < 2; i++) {
                assertEquals(past, year(Dates.toDate(text, DatePattern.of(pattern))), pattern);
            }
        }
        for (var i = 0; i < 2; i++) {
            // A year of four letters reads two digits as they are
            var calendar = Calendar.getInstance();
            calendar.setTime(Dates.toDate("01-01-02", DatePattern.of("yyyy-MM-dd")));
            assertEquals(1, calendar.get(Calendar.YEAR));
        }
    }

    @Test
    void staysStrictAfterALenientReading() {
        assertEquals(LocalDate.of(2026, 3, 1), local(Dates.toDate("03/01/2026", DatePattern.of("MM/dd/yyyy"))));
        assertNull(Dates.toDate("02/30/2026", DatePattern.of("MM/dd/yyyy")));
        assertNull(Dates.toDate("02/30/2026", DatePattern.of("MM/dd/yyyy")));
        assertEquals(LocalDate.of(2026, 3, 1), local(Dates.toDate("03/01/2026", DatePattern.of("MM/dd/yyyy"))));
    }

    @Test
    void readsEveryPatternOfManyAsTheFirstTime() {
        for (var round = 0; round < 2; round++) {
            for (var i = 1; i <= 40; i++) {
                var pattern = "yyyy-MM-dd'" + "x".repeat(i) + "'";
                var text = "2026-12-12" + "x".repeat(i);
                assertEquals(LocalDate.of(2026, 12, 12), local(Dates.toDate(text, DatePattern.of(pattern))), pattern);
            }
        }
    }

    @Test
    void writesAnOffsetOfOneLetterInHours() {
        TimeZone.setDefault(TimeZone.getTimeZone("GMT+05:30"));
        assertWrittenAsBefore("X|XX|XXX|Z", new Date(0));
        assertEquals("+05|+0530|+05:30|+0530", Dates.toString(new Date(0), DatePattern.of("X|XX|XXX|Z")));
        assertReadAsBefore("yyyy-MM-dd HH X", "2026-01-01 00 +05", "2026-01-01 00 +0530", "2026-01-01 00 Z");
        assertNull(Dates.toDate("2026-01-01 00 +0530", DatePattern.of("yyyy-MM-dd HH X")));
        assertReadAsBefore("yyyy-MM-dd HH XX", "2026-01-01 00 +0530", "2026-01-01 00 +05");
        assertReadAsBefore("yyyy-MM-dd HH XXX", "2026-01-01 00 +05:30", "2026-01-01 00 +0530");
    }

    @Test
    void readsAQuotedTextAsItIsWrittenAndANameInAnyCase() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        assertReadAsBefore("yyyy-MM-dd'Q'", "2026-01-01Q", "2026-01-01q");
        assertNull(Dates.toDate("2026-01-01q", DatePattern.of("yyyy-MM-dd'Q'")));
        assertNull(Dates.toDate("2026-01-01t10", DatePattern.of("yyyy-MM-dd'T'HH")));
        assertNull(Dates.toDate("2026 z", DatePattern.of("yyyy X")));
        assertReadAsBefore("EEE, dd MMM yyyy hh a G z",
                "THU, 01 jan 2026 03 pm ad utc",
                "thu, 01 JAN 2026 03 PM AD pst");
    }

    @Test
    void readsTheHalfOfTheDayWithoutAnHour() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        assertEquals(new Date(12 * 3_600_000L), Dates.toDate("PM", DatePattern.of("a")));
        assertEquals(new Date(0), Dates.toDate("AM", DatePattern.of("a")));
        assertReadAsBefore("a", "PM", "AM");
        assertReadAsBefore("yyyy-MM-dd mm a", "2026-01-01 30 PM", "2026-01-01 30 AM");
        assertReadAsBefore("yyyy-MM-dd hh a", "2026-01-01 12 AM", "2026-01-01 12 PM", "2026-01-01 03 PM");
        assertReadAsBefore("yyyy-MM-dd HH a", "2026-01-01 13 AM", "2026-01-01 13 PM");
    }

    @Test
    void completesAWeekAndADayOfTheWeekToADate() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        assertEquals(LocalDate.of(2026, 3, 1), local(Dates.toDate("2026-10", DatePattern.of("YYYY-ww"))));
        assertEquals(LocalDate.of(2026, 3, 4), local(Dates.toDate("2026-10-3", DatePattern.of("YYYY-ww-u"))));
        assertReadAsBefore("YYYY-ww", "2026-10", "2026-01", "2026-54");
        assertReadAsBefore("YYYY", "2026");
        assertReadAsBefore("yyyy-ww", "2026-10");
        assertReadAsBefore("ww", "10");
        assertReadAsBefore("yyyy-MM-W", "2026-03-2", "2026-03-9");
        assertReadAsBefore("yyyy-MM-F", "2026-03-2");
        assertReadAsBefore("yyyy-MM EEE", "2026-03 Wed");
        assertReadAsBefore("yyyy EEE", "2026 Wed");
        assertReadAsBefore("EEE", "Wed");
        assertReadAsBefore("DDD", "064", "366");
        assertReadAsBefore("MM-dd", "03-05", "02-29");
        assertReadAsBefore("HH:mm", "10:15");
    }

    @Test
    void checksADayOfTheWeekInTheCenturyOfAYearOfTwoDigits() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        var past = LocalDate.now(ZoneId.of("UTC")).minusYears(36).withDayOfYear(1);
        var date = Date.from(past.atStartOfDay(ZoneId.of("UTC")).toInstant());
        for (var pattern : new String[]{"EEE dd MMM yy", "u dd MM yy", "yy-DDD EEEE"}) {
            var text = new SimpleDateFormat(pattern, Locale.US).format(date);
            assertEquals(date, Dates.toDate(text, DatePattern.of(pattern)), text);
            var nextDay = new SimpleDateFormat(pattern, Locale.US).format(new Date(date.getTime() + 86_400_000L));
            var wrong = pattern.startsWith("yy") ? text.substring(0, 6) + nextDay.substring(6)
                    : nextDay.substring(0, 3) + text.substring(3);
            assertNull(Dates.toDate(wrong, DatePattern.of(pattern)), wrong);
        }
        assertReadAsBefore("EEE dd MMM yy", "Mon 01 Jan 1990", "Tue 01 Jan 1990", "Mon 01 Jan 090");
    }

    @Test
    void readsAWeekOfAYearOfTwoDigits() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        var year = LocalDate.now(ZoneId.of("UTC")).getYear() - 36;
        var text = String.format("%02d-10-3", year % 100);
        assertReadAsBefore("YY-ww-u", text);
        assertEquals(year, year(Dates.toDate(text, DatePattern.of("YY-ww-u"))));
    }

    /**
     * Until 1900 a {@link Date} takes the standard time of a zone, where the clocks of its city showed the local mean
     * time, minutes away: a date read as that local time would fall on another time of the day, or on the day before.
     */
    @Test
    void readsAndWritesADateBeforeTheStandardTimeAsADateHoldsIt() {
        var read = "MM/dd/yyyy HH:mm:ss";
        for (var zone : new String[]{"America/New_York", "Europe/Kyiv", "Europe/Paris", "Asia/Tokyo", "UTC"}) {
            TimeZone.setDefault(TimeZone.getTimeZone(zone));
            assertReadAsBefore("MM/dd/yyyy", "01/01/1800", "01/01/1900", "01/01/1901");
            for (var text : new String[]{"03/15/1583 08:00:00",
                    "01/01/1800 00:00:00",
                    "12/31/1899 23:59:59",
                    "01/01/1900 00:00:00",
                    "07/04/1900 12:30:00",
                    "12/31/1900 23:59:59",
                    "01/01/1901 00:00:00"}) {
                assertReadAsBefore(read, text);
                var date = readBefore(read, text);
                assertWrittenAsBefore("yyyy-MM-dd HH:mm:ss Z", date);
                assertWrittenAsBefore("EEE, d MMM yyyy HH:mm z", date);
                assertEquals(text, Dates.toString(Dates.toDate(text, DatePattern.of(read)), DatePattern.of(read)), zone);
            }
        }
    }

    @Test
    void readsNoDateThatADateDoesNotHold() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        assertReadAsBefore("yyyy-MM-dd", "292278994-01-01", "292278995-01-01", "292278994-12-31", "999999999-01-01");
        assertNull(Dates.toDate("292278995-01-01", DatePattern.of("yyyy-MM-dd")));
        assertNull(Dates.toDate("292278995-01-01 UTC", DatePattern.of("yyyy-MM-dd z")));
        assertNull(Dates.toDate("292278995-01-01 +0000", DatePattern.of("yyyy-MM-dd Z")));
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
        assertNull(Dates.toDate("292278995-01-01", DatePattern.of("yyyy-MM-dd")));
    }

    @Test
    void takesAnOffsetWrittenAsANumberBeforeTheNameOfAZone() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        assertEquals(Date.from(Instant.parse("2025-12-31T23:00:00Z")),
                Dates.toDate("2026-01-01 UTC +0100", DatePattern.of("yyyy-MM-dd z Z")));
        assertReadAsBefore("yyyy-MM-dd z Z", "2026-01-01 UTC +0100", "2026-01-01 UTC +0000", "2026-01-01 CET +0500");
        assertReadAsBefore("yyyy-MM-dd Z z", "2026-01-01 +0100 UTC");
    }

    @Test
    void tellsTheStandardTimeFromTheDaylightSavingTimeByTheNameOfAZone() {
        for (var zone : new String[]{"UTC", "America/New_York", "Europe/Paris", "Asia/Kolkata"}) {
            TimeZone.setDefault(TimeZone.getTimeZone(zone));
            // The hour that the clocks repeat
            assertReadAsBefore("yyyy-MM-dd HH:mm z", "2026-10-25 02:30 CET", "2026-10-25 02:30 CEST");
            assertReadAsBefore("yyyy-MM-dd HH:mm z", "2026-11-01 01:30 PST", "2026-11-01 01:30 PDT");
            assertReadAsBefore("yyyy-MM-dd HH:mm zzzz",
                    "2026-11-01 01:30 Pacific Standard Time",
                    "2026-11-01 01:30 Pacific Daylight Time");
            // The hour that the clocks skip
            assertReadAsBefore("yyyy-MM-dd HH:mm z", "2026-03-29 02:30 CET", "2026-03-29 02:30 CEST");
            // The name of the other time of the year
            assertReadAsBefore("yyyy-MM-dd z", "2026-01-01 EDT", "2026-01-01 EST", "2026-07-01 EST", "2026-07-01 EDT");
            assertReadAsBefore("'at' HH z, yyyy-MM-dd", "at 10 EDT, 2026-01-01", "at 10 est, 2026-07-01");
            assertReadAsBefore("yyyy-MM-dd zzzz",
                    "2026-07-01 Eastern Standard Time",
                    "2026-01-01 Eastern Daylight Time");
            assertReadAsBefore("yyyy-MM-dd HH:mm z",
                    "2026-07-01 02:30 GMT+02:00",
                    "2026-07-01 02:30 GMT",
                    "2026-07-01 02:30 UTC");
        }
        assertEquals(Date.from(Instant.parse("2026-10-25T01:30:00Z")),
                Dates.toDate("2026-10-25 02:30 CET", DatePattern.of("yyyy-MM-dd HH:mm z")));
        assertEquals(Date.from(Instant.parse("2026-10-25T00:30:00Z")),
                Dates.toDate("2026-10-25 02:30 CEST", DatePattern.of("yyyy-MM-dd HH:mm z")));
        assertEquals(Date.from(Instant.parse("2026-01-01T04:00:00Z")),
                Dates.toDate("2026-01-01 EDT", DatePattern.of("yyyy-MM-dd z")));
    }

    @Test
    void readsANameOfTheZoneOfTheServerAsItWritesIt() {
        var date = Date.from(Instant.parse("2026-07-01T10:15:00Z"));
        var zones = new String[]{"Asia/Kolkata", "Europe/London", "Asia/Jerusalem", "Europe/Dublin", "America/Chicago"};
        for (var zone : zones) {
            TimeZone.setDefault(TimeZone.getTimeZone(zone));
            for (var pattern : new String[]{"yyyy-MM-dd HH:mm z", "zzzz yyyy-MM-dd HH:mm"}) {
                var text = Dates.toString(date, DatePattern.of(pattern));
                assertEquals(date, Dates.toDate(text, DatePattern.of(pattern)), text);
                assertReadAsBefore(pattern, text);
            }
        }
    }

    @Test
    void writesADateBeforeTheCalendarOfTodayAsTheCalendarOfThatTime() {
        for (var zone : new String[]{"UTC", "America/New_York", "Asia/Tokyo"}) {
            TimeZone.setDefault(TimeZone.getTimeZone(zone));
            for (var date : new Date[]{new GregorianCalendar(1500, Calendar.FEBRUARY, 29).getTime(),
                    new GregorianCalendar(1500, Calendar.JUNE, 15, 13, 5, 9).getTime(),
                    new GregorianCalendar(1000, Calendar.DECEMBER, 31, 23, 59, 59).getTime(),
                    new GregorianCalendar(1582, Calendar.OCTOBER, 4).getTime(),
                    new GregorianCalendar(1582, Calendar.OCTOBER, 15).getTime(),
                    new Date(-70_000_000_000_000L)}) {
                assertWrittenAsBefore("yyyy-MM-dd EEE EEEE D u w W F YYYY G", date);
                assertWrittenAsBefore("yy MMM d HH:mm:ss.SSS h K k a Z XXX", date);
                assertWrittenAsBefore("MM/dd/yyyy", date);
            }
        }
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        var leapDay = new GregorianCalendar(1500, Calendar.FEBRUARY, 29).getTime();
        assertEquals("1500-02-29 Sat", Dates.toString(leapDay, DatePattern.of("yyyy-MM-dd EEE")));
    }

    @Test
    void readsADateBeforeTheCalendarOfTodayAsItWritesIt() {
        for (var zone : new String[]{"UTC", "America/New_York", "Asia/Tokyo"}) {
            TimeZone.setDefault(TimeZone.getTimeZone(zone));
            var date = new GregorianCalendar(1500, Calendar.JUNE, 15, 13, 5, 9).getTime();
            for (var pattern : new String[]{"yyyy-MM-dd HH:mm:ss", "EEE, d MMM yyyy HH:mm:ss", "u dd.MM.yyyy HH:mm:ss",
                    "yyyy-MM-dd HH:mm:ss Z", "yyyy-MM-dd HH:mm:ss XXX"}) {
                var text = Dates.toString(date, DatePattern.of(pattern));
                assertEquals(date, Dates.toDate(text, DatePattern.of(pattern)), text);
                assertReadAsBefore(pattern, text);
            }
            assertReadAsBefore("EEE, d MMM yyyy",
                    "Mon, 15 Jun 1500",
                    "Fri, 15 Jun 1500",
                    "Fri, 15 Jun 2026",
                    "Mon, 15 Jun 2026");
            // The ten days that the change of the calendar skipped
            assertReadAsBefore("yyyy-MM-dd", "1582-10-04", "1582-10-05", "1582-10-10", "1582-10-14", "1582-10-15");
            assertNull(Dates.toDate("1582-10-10", DatePattern.of("yyyy-MM-dd")));
            assertReadAsBefore("yyyy-MM-dd", "0001-01-01", "0999-12-31");
        }
    }

    /** Checks that the pattern reads each text as a strict {@link SimpleDateFormat} of the US reads it. */
    private static void assertReadAsBefore(String pattern, String... texts) {
        for (var text : texts) {
            assertEquals(readBefore(pattern, text), Dates.toDate(text, DatePattern.of(pattern)), pattern + " " + text);
        }
    }

    private static @Nullable Date readBefore(String pattern, String text) {
        var format = new SimpleDateFormat(pattern, Locale.US);
        format.setLenient(false);
        var position = new ParsePosition(0);
        var date = format.parse(text, position);
        return position.getIndex() == text.length() ? date : null;
    }

    /** Checks that the pattern writes the date as a {@link SimpleDateFormat} of the US writes it. */
    private static void assertWrittenAsBefore(String pattern, Date date) {
        var expected = new SimpleDateFormat(pattern, Locale.US).format(date);
        assertEquals(expected, Dates.toString(date, DatePattern.of(pattern)), pattern);
    }

    private static int year(Date date) {
        return local(date).getYear();
    }

    private static LocalDate local(Date date) {
        return date.toInstant().atZone(TimeZone.getDefault().toZoneId()).toLocalDate();
    }
}
