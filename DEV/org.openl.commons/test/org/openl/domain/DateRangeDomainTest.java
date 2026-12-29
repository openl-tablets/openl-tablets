package org.openl.domain;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Iterator;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.TimeZone;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DateRangeDomainTest {

    private static final Locale DEFAULT_LOCALE = Locale.getDefault();
    private static final TimeZone DEFAULT_TIMEZONE = TimeZone.getDefault();

    @BeforeAll
    static void setUp() {
        Locale.setDefault(Locale.US);
        // set +2 as default
        TimeZone defaultTimeZone = TimeZone.getTimeZone("Europe/Helsinki");
        TimeZone.setDefault(defaultTimeZone);
    }

    @AfterAll
    static void tearDown() {
        Locale.setDefault(DEFAULT_LOCALE);
        TimeZone.setDefault(DEFAULT_TIMEZONE);
    }

    @Test
    void test() {
        final Date min = createDate(2020, 1, 1);
        final Date max = createDate(2020, 3, 31);

        final var dateRange = new DateRangeDomain(min, max);
        assertEquals(min, dateRange.getMin());
        assertEquals(max, dateRange.getMax());
        assertEquals(createDate(2020, 2, 1), dateRange.getValue(31));
        assertEquals(31, dateRange.getIndex(createDate(2020, 2, 1)));
        assertEquals(90, dateRange.getIndex(max));
        assertEquals(-1, dateRange.getIndex(createDate(2019, 12, 30)));
        assertEquals(-1, dateRange.getIndex(createDate(2020, 4, 1)));
        assertTrue(dateRange.selectObject(createDate(2020, 2, 1)));
        assertTrue(dateRange.selectObject(createDate(2020, 1, 2)));
        assertTrue(dateRange.selectObject(createDate(2020, 3, 30)));
        assertTrue(dateRange.selectObject(min));
        assertTrue(dateRange.selectObject(max));
        assertFalse(dateRange.selectObject(createDate(2019, 12, 31)));
        assertFalse(dateRange.selectObject(createDate(2020, 4, 1)));
        assertNull(dateRange.getValue(100));

        final Iterator<Date> it = dateRange.iterator();
        final var dateTime = min.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime();
        for (var i = 0; i < 91; i++) {
            assertTrue(it.hasNext());
            it.remove(); //did nothing
            final Date expected = Date.from(dateTime.plusDays(i).atZone(ZoneId.systemDefault()).toInstant());
            final var actual = it.next();
            assertEquals(expected, actual);
        }
        assertFalse(it.hasNext());
    }

    @Test
    void aRangeThatEndsBeforeItStartsHasNoValues() {
        var dateRange = new DateRangeDomain(createDate(2020, 1, 2), createDate(2020, 1, 1));

        assertEquals(0, dateRange.size());
        assertNull(dateRange.getValue(0));
        assertFalse(dateRange.iterator().hasNext());
    }

    /** A clock change of two hours, a day that the calendar skips and a clock change at midnight. */
    @ParameterizedTest
    @CsvSource({"Antarctica/Troll, 2026-03-28, 2026-03-30, 3", "Pacific/Apia, 2011-12-29, 2012-01-02, 4",
            "America/Sao_Paulo, 2018-11-03, 2018-11-06, 4"})
    void theArrayHasTheDatesOfTheIterator(String zone, LocalDate min, LocalDate max, int days) {
        var zoneOfTheTest = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone(zone));
        try {
            var dateRange = new DateRangeDomain(createDate(min.getYear(), min.getMonthValue(), min.getDayOfMonth()),
                    createDate(max.getYear(), max.getMonthValue(), max.getDayOfMonth()));
            var dates = new ArrayList<Date>();
            dateRange.forEach(dates::add);

            assertEquals(days, dates.size());
            assertArrayEquals(dates.toArray(new Date[0]), (Date[]) dateRange.toArray(Date.class));
        } finally {
            TimeZone.setDefault(zoneOfTheTest);
        }
    }

    private static Date createDate(int year, int month, int dayOfMonth) {
        var cal = new GregorianCalendar();
        cal.set(year, month - 1, dayOfMonth, 0, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTime();
    }

    @Test
    void anExhaustedIteratorHasNothingToAnswerWith() {
        var day = new GregorianCalendar(2020, Calendar.MARCH, 1).getTime();
        var it = new DateRangeDomain(day, day).iterator();

        assertEquals(day, it.next());
        assertFalse(it.hasNext());
        assertThrows(NoSuchElementException.class, it::next);
    }
}
