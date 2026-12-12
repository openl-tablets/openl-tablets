package org.openl.rules.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.Date;
import java.util.TimeZone;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * A pattern used again reads and writes dates as it did the first time, in the time zone of the server of the moment.
 *
 * @author Yury Molchan
 */
class DatesFormatsTest {

    private final TimeZone zone = TimeZone.getDefault();

    @AfterEach
    void restore() {
        TimeZone.setDefault(zone);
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
            assertTrue(DatePattern.hasShortYear(pattern), pattern);
        }
        for (var pattern : new String[]{"", "MM/dd/yyyy", "YYYY-ww", "yyyyYYYY", "'yy'yyyy", "yyy", "'y''y' yyyy"}) {
            assertFalse(DatePattern.hasShortYear(pattern), pattern);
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

    private static int year(Date date) {
        return local(date).getYear();
    }

    private static LocalDate local(Date date) {
        return date.toInstant().atZone(TimeZone.getDefault().toZoneId()).toLocalDate();
    }
}
