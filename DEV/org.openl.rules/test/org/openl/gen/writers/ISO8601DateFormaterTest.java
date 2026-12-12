package org.openl.gen.writers;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;

import org.junit.jupiter.api.Test;

class ISO8601DateFormaterTest {

    private static Date dateOf(LocalDateTime time) {
        return Date.from(time.atZone(ZoneId.systemDefault()).toInstant());
    }

    @Test
    void writesDateAndTime() {
        assertEquals("2026-03-02T10:15:30Z",
                ISO8601DateFormater.format(dateOf(LocalDateTime.of(2026, 3, 2, 10, 15, 30))));
    }

    @Test
    void writesDayAloneAtMidnight() {
        assertEquals("2026-03-02", ISO8601DateFormater.format(dateOf(LocalDateTime.of(2026, 3, 2, 0, 0))));
    }

    @Test
    void dropsMilliseconds() {
        assertEquals("2026-03-02",
                ISO8601DateFormater.format(dateOf(LocalDateTime.of(2026, 3, 2, 0, 0, 0, 500_000_000))));
        assertEquals("1999-12-31T23:59:59Z",
                ISO8601DateFormater.format(dateOf(LocalDateTime.of(1999, 12, 31, 23, 59, 59, 999_000_000))));
    }

    @Test
    void writesSqlDate() {
        var date = new java.sql.Date(dateOf(LocalDateTime.of(2026, 3, 2, 0, 0)).getTime());
        assertEquals("2026-03-02", ISO8601DateFormater.format(date));
    }
}
