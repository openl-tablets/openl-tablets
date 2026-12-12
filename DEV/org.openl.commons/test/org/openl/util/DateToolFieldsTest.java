package org.openl.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.SimpleTimeZone;
import java.util.SplittableRandom;
import java.util.TimeZone;
import java.util.function.Function;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The fields of a date are the ones the calendar of the server gives in the time zone of the server.
 *
 * @author Yury Molchan
 */
class DateToolFieldsTest {

    private final TimeZone zone = TimeZone.getDefault();
    private final Locale locale = Locale.getDefault(Locale.Category.FORMAT);

    @AfterEach
    void restore() {
        TimeZone.setDefault(zone);
        Locale.setDefault(Locale.Category.FORMAT, locale);
    }

    @Test
    void givesTheFieldsOfTheCalendarInEveryTimeZone() {
        Locale.setDefault(Locale.Category.FORMAT, Locale.US);
        var random = new SplittableRandom(2026);
        for (var id : TimeZone.getAvailableIDs()) {
            TimeZone.setDefault(TimeZone.getTimeZone(id));
            for (var i = 0; i < 300; i++) {
                checkAllFields(new Date(random.nextLong(-12_300_000_000_000L, 253_402_400_000_000L)));
            }
            // around the changes of the clocks of recent years
            for (var i = 0; i < 300; i++) {
                checkAllFields(new Date(random.nextLong(1_600_000_000_000L, 1_900_000_000_000L)));
            }
        }
    }

    @Test
    void givesTheFieldsOfTheCalendarOfTheLocale() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Bangkok"));
        var random = new SplittableRandom(12);
        for (var tag : new String[]{"th-TH", "th-TH-u-nu-thai", "ja-JP-u-ca-japanese", "en-US-u-tz-uslax", "de-DE"}) {
            Locale.setDefault(Locale.Category.FORMAT, Locale.forLanguageTag(tag));
            for (var i = 0; i < 2000; i++) {
                checkAllFields(new Date(random.nextLong(-62_000_000_000_000L, 253_402_400_000_000L)));
            }
        }
    }

    @Test
    void givesTheFieldsOfTheCalendarInACustomTimeZoneOfMoreThanADay() {
        Locale.setDefault(Locale.Category.FORMAT, Locale.US);
        // 1 January 1583 at midnight UTC: the local time of a zone over a day behind falls in 1582, of fewer days
        var newYear1583 = -12_212_553_600_000L;
        for (var offset : new int[]{-86_400_001, -86_400_000, 86_400_001, -200_000_000, 200_000_000}) {
            TimeZone.setDefault(new SimpleTimeZone(offset, "custom"));
            for (var shift = -2; shift <= 2; shift++) {
                checkAllFields(new Date(newYear1583 + shift * 86_400_000L));
                checkAllFields(new Date(253_402_300_800_000L + shift * 86_400_000L));
            }
        }
    }

    @Test
    void givesNoFieldOfNoDate() {
        assertNull(DateTool.year(null));
        assertNull(DateTool.hour(null));
        assertNull(DateTool.amPm(null));
    }

    private static void checkAllFields(Date date) {
        check(date, Calendar.YEAR, DateTool::year, 0);
        check(date, Calendar.MONTH, DateTool::month, 1);
        check(date, Calendar.DAY_OF_MONTH, DateTool::dayOfMonth, 0);
        check(date, Calendar.DAY_OF_YEAR, DateTool::dayOfYear, 0);
        check(date, Calendar.DAY_OF_WEEK, DateTool::dayOfWeek, 0);
        check(date, Calendar.HOUR_OF_DAY, DateTool::hourOfDay, 0);
        check(date, Calendar.HOUR, DateTool::hour, 0);
        check(date, Calendar.MINUTE, DateTool::minute, 0);
        check(date, Calendar.SECOND, DateTool::second, 0);
        assertEquals(calendar(date).get(Calendar.AM_PM) == Calendar.AM ? "AM" : "PM", DateTool.amPm(date),
            () -> "AM/PM of " + date.getTime() + " in " + TimeZone.getDefault().getID());
    }

    private static void check(Date date, int field, Function<Date, Integer> tool, int shift) {
        var expected = calendar(date).get(field) + shift;
        assertEquals(expected, tool.apply(date),
            () -> "Field " + field + " of " + date.getTime() + " in " + TimeZone.getDefault().getID() + " / "
                    + Locale.getDefault(Locale.Category.FORMAT));
    }

    private static Calendar calendar(Date date) {
        var calendar = Calendar.getInstance();
        calendar.setTime(date);
        return calendar;
    }
}
