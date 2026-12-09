package org.openl.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * @author Yury Molchan
 */
class IntRangeDomainTest {

    @ParameterizedTest
    @CsvSource({
            "0, 0, 1, 1",
            "0, 0, 3, 1",
            "0, 2, 1, 3",
            "0, 2, 2, 2",
            "0, 6, 3, 3",
            "0, 7, 3, 3",
            "1, 0, 1, 0",
            "2147483646, 2147483647, 1, 2",
            "-2147483648, -2147483647, 5, 1"})
    void sizeIsTheNumberOfValues(int min, int max, int step, int size) {
        var it = new IntRangeDomain(min, max).iterate(step);
        var values = new ArrayList<Integer>();
        while (it.hasNext() && values.size() <= size) {
            values.add(it.nextInt());
        }

        assertEquals(size, it.size());
        assertEquals(size, values.size());
    }

    @ParameterizedTest
    @CsvSource({"2147483646, 2147483647", "2147483647, 2147483647"})
    void stopsAtTheLargestInt(int min, int max) {
        var it = new IntRangeDomain(min, max).iterate(1);
        var values = new ArrayList<Integer>();
        while (it.hasNext() && values.size() < 3) {
            values.add(it.nextInt());
        }

        assertEquals(max - min + 1, values.size());
        assertFalse(it.hasNext());
        it.reset();
        assertEquals(List.of(min), List.of(it.nextInt()));
    }
}
