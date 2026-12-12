package org.openl.rules.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;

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
        assertEquals("MM/dd/yyyy", DatePattern.of(" ").format().toPattern());
        assertEquals(" ", DatePattern.of(" ").toString());
        assertFalse(DatePattern.of("yy").isBlank());
        assertTrue(DatePattern.of("yy").isShortYear());
        assertFalse(DatePattern.of("yyyy").isShortYear());
    }

    @Test
    void datePatternOfATextIsFoundAgain() {
        assertSame(DatePattern.of("dd.MM.yyyy"), DatePattern.of("dd.MM.yyyy"));
        var first = DatePattern.of("yyyy.MM.dd");
        for (var i = 0; i < 100; i++) {
            DatePattern.of("yyyy-MM-dd'" + i + "'");
        }
        assertEquals(first, DatePattern.of("yyyy.MM.dd"));
        assertSame(first.format(), first.format());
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

    @Test
    void messagePatternRefusesAnArgumentThatIsNoNumber() {
        assertThrows(IllegalArgumentException.class, () -> MessagePattern.of("Hello, {name}!"));
    }
}
