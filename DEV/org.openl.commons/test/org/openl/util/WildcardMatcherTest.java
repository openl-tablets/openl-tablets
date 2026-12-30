package org.openl.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import org.junit.jupiter.api.Test;

class WildcardMatcherTest {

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
