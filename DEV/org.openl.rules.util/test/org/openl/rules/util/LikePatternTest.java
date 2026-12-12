package org.openl.rules.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * @author Yury Molchan
 */
class LikePatternTest {

    @Test
    void matchesAnEmptyTextOnlyWhenEmpty() {
        assertTrue(LikePattern.of("").matches(""));
        assertFalse(LikePattern.of("").matches("a"));
    }

    @Test
    void isThePatternItIsWrittenAs() {
        assertEquals("[A-D]##", LikePattern.of("[A-D]##").toString());
        assertEquals(LikePattern.of("[A-D]##"), LikePattern.of("[A-D]##"));
        assertEquals(LikePattern.of("[A-D]##").hashCode(), LikePattern.of("[A-D]##").hashCode());
    }

    @Test
    void compilesAValidPattern() {
        assertTrue(LikePattern.of("[A-D]####").matches("B1010"));
    }

    @Test
    void matchesACaretAsItself() {
        assertTrue(LikePattern.of("x^2").matches("x^2"));
        assertTrue(LikePattern.of("[^a]").matches("^"));
        assertTrue(LikePattern.of("[^a]").matches("a"));
        assertFalse(LikePattern.of("[^a]").matches("b"));
        assertTrue(LikePattern.of("[!^]").matches("b"));
        assertFalse(LikePattern.of("[!^]").matches("^"));
    }

    @Test
    void matchesAnAmpersandInASetAsItself() {
        assertTrue(LikePattern.of("[a&&b]").matches("a"));
        assertTrue(LikePattern.of("[a&&b]").matches("&"));
        assertFalse(LikePattern.of("[a&&b]").matches("c"));
    }

    @Test
    void rejectsAReversedRange() {
        var error = assertThrows(IllegalArgumentException.class, () -> LikePattern.of("[a-A]"));
        assertEquals("Illegal character range", error.getMessage());
    }

    @Test
    void rejectsAnUnclosedSet() {
        assertThrows(IllegalArgumentException.class, () -> LikePattern.of("[ab"));
    }
}
