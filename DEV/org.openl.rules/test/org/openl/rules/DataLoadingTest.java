package org.openl.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

import org.junit.jupiter.api.Test;

class DataLoadingTest {

    private static final String SRC = "test/rules/DataLoading.xls";

    @Test
    void testMethodOverload1() {
        ITestI instance = TestUtils.create(SRC, ITestI.class);

        var res = instance.getDateSet();
        Date[] expected = {date(2010, 12, 31), date(2012, 1, 1)};

        for (var i = 0; i < expected.length; i++) {
            assertEquals(expected[i], res[i]);
        }

        var resCal = instance.getCalendarSet();
        Calendar[] expectedCal = {cal(expected[0]), cal(expected[1])};

        for (var i = 0; i < expectedCal.length; i++) {
            assertEquals(expectedCal[i], resCal[i]);
        }

    }

    private static Date date(int year, int month, int day) {
        return Date.from(LocalDate.of(year, month, day).atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    private Calendar cal(Date date) {
        Calendar c = Calendar.getInstance(Locale.US);
        c.setTime(date);
        return c;
    }

    public interface ITestI {
        Date[] getDateSet();

        Calendar[] getCalendarSet();
    }

}
