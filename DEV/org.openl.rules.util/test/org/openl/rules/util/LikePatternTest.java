package org.openl.rules.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.regex.PatternSyntaxException;

import org.junit.jupiter.api.Test;

/**
 * @author Yury Molchan
 */
class LikePatternTest {

    @Test
    void compilesAValidPattern() {
        assertTrue(LikePattern.compile("[A-D]####").matcher("B1010").matches());
    }

    @Test
    void matchesACaretAsItself() {
        assertTrue(LikePattern.compile("x^2").matcher("x^2").matches());
        assertTrue(LikePattern.compile("[^a]").matcher("^").matches());
        assertTrue(LikePattern.compile("[^a]").matcher("a").matches());
        assertFalse(LikePattern.compile("[^a]").matcher("b").matches());
        assertTrue(LikePattern.compile("[!^]").matcher("b").matches());
        assertFalse(LikePattern.compile("[!^]").matcher("^").matches());
    }

    @Test
    void matchesAnAmpersandInASetAsItself() {
        assertTrue(LikePattern.compile("[a&&b]").matcher("a").matches());
        assertTrue(LikePattern.compile("[a&&b]").matcher("&").matches());
        assertFalse(LikePattern.compile("[a&&b]").matcher("c").matches());
    }

    @Test
    void rejectsAReversedRange() {
        var error = assertThrows(PatternSyntaxException.class, () -> LikePattern.compile("[a-A]"));
        assertEquals("Illegal character range", error.getDescription());
    }

    @Test
    void rejectsAnUnclosedSet() {
        assertThrows(PatternSyntaxException.class, () -> LikePattern.compile("[ab"));
    }
}
