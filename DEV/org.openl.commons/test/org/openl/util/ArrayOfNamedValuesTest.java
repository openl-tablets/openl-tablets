package org.openl.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Date;
import java.util.GregorianCalendar;

import org.junit.jupiter.api.Test;

class ArrayOfNamedValuesTest {

    @Test
    void namesAndValues() {
        var values = new ArrayOfNamedValues(new String[]{"a", "b"}, new Object[]{1, "text"});

        assertEquals(2, values.size());
        assertEquals("b", values.getName(1));
        assertEquals("text", values.getValue(1));
        assertEquals("a = 1, b = text", values.toString());
    }

    @Test
    void datesAreWrittenWithoutTime() {
        Date date = new GregorianCalendar(2024, 1, 29, 23, 59).getTime();
        var values = new ArrayOfNamedValues(new String[]{"date", "empty"}, new Object[]{date, null});

        assertEquals("date = 02/29/2024, empty = null", values.toString());
    }

    @Test
    void sqlDatesAreWrittenAsDates() {
        var date = java.sql.Date.valueOf("2024-12-31");
        var values = new ArrayOfNamedValues(new String[]{"date"}, new Object[]{date});

        assertEquals("date = 12/31/2024", values.toString());
    }
}
