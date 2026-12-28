package org.openl.rules.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "[a-A]|Illegal character range",
            "[ab|Unclosed character class",
            "*a*[a-A]|Illegal character range",
            "*a*[ab|Unclosed character class",
            "*a*[]|Unclosed character class",
    })
    void rejectsAWrongSet(String pattern, String reason) {
        var error = assertThrows(IllegalArgumentException.class, () -> LikePattern.of(pattern));
        assertEquals(reason, error.getMessage());
    }

    @Test
    void matchesManyRepeatedCharactersInAShortTime() {
        // A request can hold such a pattern: each repeated character must not multiply the time of the match
        var text = "a".repeat(1000);
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            assertFalse(LikePattern.of("*a".repeat(12) + "*b").matches(text));
            assertTrue(LikePattern.of("*a".repeat(12) + "*").matches(text));
            assertFalse(LikePattern.of("?+".repeat(12) + "b").matches(text));
            assertFalse(LikePattern.of("@+".repeat(12) + "b").matches(text));
            assertFalse(LikePattern.of("[a-c]+".repeat(12) + "b").matches(text));
            assertFalse(LikePattern.of("#+".repeat(12) + "b").matches("1".repeat(1000)));
        });
    }

    @Test
    void matchesAShortTextWithHundredsOfWildcardsInAShortTime() {
        var pattern = LikePattern.of("*".repeat(500) + "b");
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            for (var i = 0; i < 20_000; i++) {
                assertFalse(pattern.matches(""));
                assertFalse(pattern.matches("a"));
                assertTrue(pattern.matches("b"));
            }
        });
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', ignoreLeadingAndTrailingWhitespace = false, value = {
            "*a*|a|true",
            "*a*|bab|true",
            "*a*|bbb|false",
            "**|''|true",
            "**|ab|true",
            "@+#+|ab12|true",
            "@+#+|ab|false",
            "@+#+|12|false",
            "@+#+|ab12c|false",
            "#+#+|1|false",
            "#+#+|12|true",
            "*[!0-9]+|12a|true",
            "*[!0-9]+|a12|false",
            "*[]]+|a]]|true",
            "*[]a]+|b]a|true",
            "*[]a]+|b]b|false",
            "*[[]+|a[|true",
            "*\\*|a\\b|true",
            "*\\*|ab|false",
            "*.*|a.b|true",
            "*.*|ab|false",
            "*+*|a+b|true",
            "*+*|ab|false",
            "a b c|a  b \tc|true",
            "a b c|a bc|false",
            "*\uD83D\uDE00*|a\uD83D\uDE00b|true",
            "?+?+|\uD83D\uDE00|false",
            "*@*|1\u00D82|true",
            "#+#+|\u0661\u0662|false",
            "[A-Z]+ [A-Z]+|JOHN SMITH|true",
            "[A-Z]+ [A-Z]+|JOHN smith|false",
            "[A-Z ]+,*|JOHN SMITH, 42|true",
            "[A-Z ]+,*|JOHN-SMITH, 42|false",
            "*[!A-Z ]+|A b|true",
            "*[!A-Z ]+|A B|false",
            "*[x-]+|a-x|true",
            "*[$-&]+|a%|true",
            "*[$-&]+|a'|false",
            "*[][a]]+|a]|true",
            "+1 (###) ###-####|+1 (415) 555-1234|true",
            "+1 ### ####|+1  555 1234|true",
            "+1 ### ####|+1 555 123|false",
    })
    void matchesSeveralRepeatedCharacters(String pattern, String text, boolean expected) {
        assertMatches(expected, pattern, text);
    }

    @Test
    void matchesALineBreakByNoWildcardButASpace() {
        assertMatches(false, "*a*", "a\n");
        assertMatches(false, "*a*", "a\nb");
        assertMatches(false, "?+?+", "a\r\n");
        assertMatches(false, "*a*", "a\u2028");
        assertMatches(true, "*a b*", "a\r\nb");
        assertMatches(true, "*[!a]*", "a\na");
    }

    /** A long text goes to another matcher than a short one. Both must give the same result. */
    private static void assertMatches(boolean expected, String pattern, String text) {
        var prefix = "~".repeat(200);
        assertEquals(expected, LikePattern.of(pattern).matches(text));
        assertEquals(expected, LikePattern.of(prefix + pattern).matches(prefix + text));
    }
}
