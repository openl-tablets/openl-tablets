package org.openl.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class WildcardMatcherTest {

    @Test
    void lastMatchIgnoresOffsetsBeyondTheLimit() {
        var suffix = new String[]{null, "first", null, "last"};

        assertEquals(3, WildcardMatcher.lastMatch(suffix, 3));
        assertEquals(1, WildcardMatcher.lastMatch(suffix, 2));
        assertEquals(-1, WildcardMatcher.lastMatch(suffix, 0));
    }

    @Test
    void capturesChooseTheLongestOrShortestNonEmptyText() {
        var suffix = new String[]{"empty", "a", "ab", "abc"};
        var longest = new String[suffix.length];
        var shortest = new String[suffix.length];

        WildcardMatcher.capture("abc", 3, suffix, longest, ch -> true, true, (start, end, tail) -> tail);
        WildcardMatcher.capture("abc", 3, suffix, shortest, ch -> true, false, (start, end, tail) -> tail);

        assertArrayEquals(new String[]{"abc", "abc", "abc", null}, longest);
        assertArrayEquals(new String[]{"a", "ab", "abc", null}, shortest);
    }

    @Test
    void singleMatchesOneCodePointExceptLineTerminators() {
        var suffix = new String[]{null, null, "emoji", "newline", "letter"};
        var result = new String[suffix.length];

        WildcardMatcher.single("😺\nA", suffix, result);

        assertArrayEquals(new String[]{"emoji", null, null, "letter", null}, result);
    }

    @Test
    void starKeepsTheFurthestCaptureWithinEachFolder() {
        var suffix = new String[]{null, "first", null, "second", "last"};
        var result = new String[suffix.length];

        WildcardMatcher.star("a/bc", 4, suffix, result, ch -> ch != '/');

        assertArrayEquals(new String[]{"first", "first", "last", "last", "last"}, result);
    }

    @Test
    void starSkipsTheMiddleOfASurrogatePair() {
        var matches = new Boolean[]{null, null, true};

        WildcardMatcher.star("😺", 2, matches, matches, ch -> true);

        assertArrayEquals(new Boolean[]{true, null, true}, matches);
    }

    @Test
    void literalCanReuseTheSuffixArrayWithoutReusingACharacter() {
        var matches = new String[]{null, "first", "second", "last"};

        WildcardMatcher.literal("aba", 3, matches, matches, "a");

        assertArrayEquals(new String[]{"first", null, "last", "last"}, matches);
    }
}
