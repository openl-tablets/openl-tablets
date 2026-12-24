package org.openl.rules.fuzzy;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;
import java.util.Objects;
import java.util.Random;

import org.apache.commons.lang3.tuple.Pair;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * @author Yury Molchan
 */
class OpenLFuzzyUtilsTest {

    @ParameterizedTest
    @CsvSource(ignoreLeadingAndTrailingWhitespace = false, value = {
            "driverAge,driver age", "Driver Age,driver age", "US State,us state", "zip_code-2,zip code 2",
            "' vehicle  year ',vehicle year", "a1,a 1", "a12,a 12", "12a,1 2a", "plan12a,plan 1 2a", "x 1a2,x 1a 2",
            "ageÉtat,age état", "a.b,a b", "'',''", "' ',''", "_,''"})
    void aTitleIsSplitIntoWords(String title, String expected) {
        assertEquals(expected, OpenLFuzzyUtils.toTokenString(title));
        assertEquals(expected, OpenLFuzzyUtils.toTokenString(expected));
    }

    @ParameterizedTest
    @ValueSource(strings = {"driver age", "a", "7", "12 a", "plan 1 2a", "x 1a 2", "policy 2024 premium"})
    void aTokenStringIsLeftAsItIs(String text) {
        assertSame(text, OpenLFuzzyUtils.toTokenString(text));
    }

    /** A space before the text makes it no token string and changes no word of it, so it is split in full. */
    @Test
    void aTextTakenForATokenStringIsOne() {
        var random = new Random(17538);
        for (var i = 0; i < 20_000; i++) {
            var text = new StringBuilder();
            for (var length = 1 + random.nextInt(8); length > 0; length--) {
                text.append("ab12 ".charAt(random.nextInt(5)));
            }
            assertEquals(OpenLFuzzyUtils.toTokenString(" " + text), OpenLFuzzyUtils.toTokenString(text.toString()),
                    () -> "'" + text + "'");
        }
    }

    @Test
    void eachWordIsMatchedOnce() {
        assertEquals(List.of(), OpenLFuzzyUtils.findMaximumMatching(List.of()));
        assertEquals(List.of(Pair.of(2, 1)), OpenLFuzzyUtils.findMaximumMatching(List.of(Pair.of(2, 1))));
        assertEquals(List.of(Pair.of(0, 1), Pair.of(1, 0)),
                OpenLFuzzyUtils.findMaximumMatching(List.of(Pair.of(0, 0), Pair.of(0, 1), Pair.of(1, 0))));
    }

    @Test
    void aTokenKeepsItsWordsAndItsHash() {
        var token = new Token("driver age", 3);

        assertArrayEquals(new String[]{"driver", "age"}, token.words());
        assertSame(token.words(), token.words());
        assertEquals(Objects.hash(3, "driver age"), token.hashCode());
        assertEquals(Objects.hash(0, null), new Token(null, 0).hashCode());
    }
}
