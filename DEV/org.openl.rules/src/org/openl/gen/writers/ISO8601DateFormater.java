package org.openl.gen.writers;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.Locale;

public final class ISO8601DateFormater {

    private ISO8601DateFormater() {
        // Utility class
    }

    private static final DateTimeFormatter ISO8601_DATE_FORMAT = DateTimeFormatter
            .ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);

    /**
     * Formats a date in the time zone of the JVM as {@code 2026-03-02T10:15:30Z}.
     *
     * <p>A date at midnight is written as the day alone, {@code 2026-03-02}. Milliseconds are not written.
     */
    public static String format(Date date) {
        // Date.toInstant() is not supported by java.sql.Date
        var time = LocalDateTime.ofInstant(Instant.ofEpochMilli(date.getTime()), ZoneId.systemDefault());
        var formatted = ISO8601_DATE_FORMAT.format(time);
        return formatted.endsWith("T00:00:00Z") ? formatted.substring(0, formatted.length() - 10) : formatted;
    }
}
