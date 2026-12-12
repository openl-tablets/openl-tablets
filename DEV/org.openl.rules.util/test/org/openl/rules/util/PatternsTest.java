package org.openl.rules.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.Date;
import java.util.TimeZone;

import org.junit.jupiter.api.Test;

/**
 * Checks the patterns of dates, numbers and messages: what they accept, what they refuse and what they are equal to.
 *
 * @author Yury Molchan
 */
class PatternsTest {

    @Test
    void datePatternIsThePatternItIsWrittenAs() {
        assertEquals("yyyy-MM-dd", DatePattern.of("yyyy-MM-dd").toString());
        assertEquals(DatePattern.of("yyyy-MM-dd"), DatePattern.of("yyyy-MM-dd"));
        assertEquals(DatePattern.of("yyyy-MM-dd").hashCode(), DatePattern.of("yyyy-MM-dd").hashCode());
        assertNotEquals(DatePattern.of("yyyy-MM-dd"), DatePattern.of("yy-MM-dd"));
    }

    @Test
    void blankDatePatternIsTheDefaultOne() {
        assertTrue(DatePattern.of(" ").isBlank());
        assertEquals("12/31/2026", DatePattern.of(" ").format(DatePattern.of("yyyy-MM-dd").parse("2026-12-31")));
        assertEquals(" ", DatePattern.of(" ").toString());
        assertFalse(DatePattern.of("yy").isBlank());
        assertTrue(DatePattern.of("yy").isShortYear());
        assertFalse(DatePattern.of("yyyy").isShortYear());
    }

    /** One pattern is used by many threads at once: it holds nothing that a use changes. */
    @Test
    void oneDatePatternServesManyThreads() {
        var pattern = DatePattern.of("yyyy-MM-dd HH:mm:ss.SSS");
        var texts = java.util.stream.IntStream.range(0, 2000)
                .mapToObj(i -> "2026-%02d-%02d %02d:%02d:%02d.%03d".formatted(1 + i % 12, 1 + i % 28, i % 24, i % 60, i % 59, i % 1000))
                .toList();

        var written = texts.parallelStream().map(text -> pattern.format(pattern.parse(text))).toList();

        assertEquals(texts, written);
    }

    @Test
    void datePatternWritesAndReadsTheLettersOfADate() {
        var date = DatePattern.of("yyyy-MM-dd HH:mm:ss.SSS").parse("2026-03-05 14:07:09.045");
        assertEquals("05.03.26", DatePattern.of("dd.MM.yy").format(date));
        assertEquals("Thu, 5 Mar 2026", DatePattern.of("EEE, d MMM yyyy").format(date));
        assertEquals("Thursday, March 5, 2026 AD", DatePattern.of("EEEE, MMMM d, yyyy G").format(date));
        assertEquals("2:07 PM", DatePattern.of("h:mm a").format(date));
        assertEquals("14 o'clock", DatePattern.of("H 'o''clock'").format(date));
        assertEquals("064 10 1 4", DatePattern.of("DDD w W u").format(date));
        assertEquals("20260305140709045", DatePattern.of("yyyyMMddHHmmssSSS").format(date));
        assertEquals(date, DatePattern.of("yyyyMMddHHmmssSSS").parse("20260305140709045"));
        assertEquals(date, DatePattern.of("EEEE, MMMM d, yyyy h:m:s.S a").parse("thursday, march 5, 2026 2:7:9.45 pm"));
        assertEquals(date, DatePattern.of("d MMM yyyy HH:mm:ss.SSS").parse("5 March 2026 14:07:09.045"));
        assertEquals(DatePattern.of("yyyy-MM-dd HH:mm:ssXXX").parse("2026-03-05 14:07:09+02:00"),
                DatePattern.of("yyyy-MM-dd HH:mm:ss Z").parse("2026-03-05 12:07:09 +0000"));
        assertNull(DatePattern.of("yyyy-MM-dd").parse("2026-02-30"));
        assertNull(DatePattern.of("yyyy-MM-dd").parse("2026-02-03 and more"));
        assertNull(DatePattern.of("MMM d").parse("5"));
    }

    @Test
    void datePatternRefusesWhatIsNoPattern() {
        assertEquals("Unterminated quote",
                assertThrows(IllegalArgumentException.class, () -> DatePattern.of("yyyy 'year")).getMessage());
        assertEquals("invalid ISO 8601 format: length=4",
                assertThrows(IllegalArgumentException.class, () -> DatePattern.of("XXXX")).getMessage());
    }

    @Test
    void datePatternRefusesALetterThatIsNoField() {
        var error = assertThrows(IllegalArgumentException.class, () -> DatePattern.of("yyyy-bb"));
        assertEquals("Illegal pattern character 'b'", error.getMessage());
    }

    @Test
    void numberPatternWritesANumber() {
        var pattern = NumberPattern.of("#,##0.00");
        assertEquals("1,234.50", pattern.format(1234.5));
        assertEquals("1,234.50", pattern.format(new BigDecimal("1234.5")));
        assertEquals("#,##0.00", pattern.toString());
        assertEquals(pattern, NumberPattern.of("#,##0.00"));
        assertEquals(pattern.hashCode(), NumberPattern.of("#,##0.00").hashCode());
    }

    @Test
    void numberPatternRefusesTwoDecimalSeparators() {
        assertThrows(IllegalArgumentException.class, () -> NumberPattern.of("#.#.#"));
        assertNull(NumberPattern.orNull("#.#.#"));
        assertEquals(NumberPattern.of("#.0"), NumberPattern.orNull("#.0"));
    }

    @Test
    void messagePatternPutsTheArgumentsInTheirPlaces() {
        var pattern = MessagePattern.of("{1} costs {0,number,#.00}");
        assertEquals("Policy costs 12.50", pattern.format(12.5, "Policy"));
        assertEquals("Policy costs 7.00", pattern.format(7, "Policy"));
        assertEquals("{1} costs {0,number,#.00}", pattern.toString());
        assertEquals(pattern, MessagePattern.of("{1} costs {0,number,#.00}"));
        assertEquals(pattern.hashCode(), MessagePattern.of("{1} costs {0,number,#.00}").hashCode());
    }

    /** A pattern kept from the time the server had another time zone writes a date in the zone of the moment. */
    @Test
    void messagePatternWritesADateInTheTimeZoneOfTheMoment() {
        var zone = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
            var pattern = MessagePattern.of("{1}: {0,date,yyyy-MM-dd HH:mm} {0,time,HH:mm z}");
            assertEquals("At: 1970-01-01 00:00 00:00 UTC", pattern.format(new Date(0), "At"));

            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"));
            assertEquals("At: 1969-12-31 16:00 16:00 PST", pattern.format(new Date(0), "At"));
            assertEquals(MessagePattern.of(pattern.toString()).format(new Date(0), "At"),
                    pattern.format(new Date(0), "At"));

            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"));
            assertEquals("At: 1970-01-01 09:00 09:00 JST", pattern.format(new Date(0), "At"));
        } finally {
            TimeZone.setDefault(zone);
        }
    }

    @Test
    void messagePatternRefusesAnArgumentThatIsNoNumber() {
        assertThrows(IllegalArgumentException.class, () -> MessagePattern.of("Hello, {name}!"));
    }
}
