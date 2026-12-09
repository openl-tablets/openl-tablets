package org.openl.rules.helpers;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * @author Yury Molchan
 */
class RangeContainsRangeTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"[5..10] | [6..9] | true",
            "[5..10] | [5..10] | true",
            "[5..10] | [1..6] | false",
            "[5..10] | [6..12] | false",
            "[5..10] | [1..12] | false",
            ">= 5 | [6..9] | true",
            "[5..10] | >= 6 | false",
            "<= 10 | <= 9 | true"})
    void intRangeContainsTheRangeInsideIt(String range, String other, boolean contains) {
        assertEquals(contains, new IntRange(range).contains(new IntRange(other)));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"(1..10) | [2..5] | true",
            "[1..10] | (1..10) | true",
            "(1..10) | [1..10] | false",
            "(1..10) | (1..10) | true",
            "[1..10) | [2..10] | false",
            "[5..10] | [1..6] | false",
            "(1..10) | [0..5] | false",
            "> 1 | [2..5] | true",
            "> 1 | >= 1 | false",
            "< 10 | (1..10) | true"})
    void doubleRangeContainsTheRangeInsideIt(String range, String other, boolean contains) {
        assertEquals(contains, new DoubleRange(range).contains(new DoubleRange(other)));
    }
}
