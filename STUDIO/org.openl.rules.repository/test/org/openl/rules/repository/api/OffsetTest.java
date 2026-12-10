package org.openl.rules.repository.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class OffsetTest {

    @ParameterizedTest
    @CsvSource({"0, 10, 0", "9, 10, 0", "10, 10, 1", "25, 10, 2", "7, 1, 7"})
    void startsAtTheOffsetInThePageItFallsIn(int offset, int size, int page) {
        var pageable = Offset.of(offset, size);

        assertEquals(offset, pageable.getOffset());
        assertEquals(size, pageable.getPageSize());
        assertEquals(page, pageable.getPageNumber());
        assertFalse(pageable.isUnpaged());
    }

    @Test
    void refusesANegativeOffsetOrAnEmptyPage() {
        assertThrows(IllegalArgumentException.class, () -> Offset.of(-1, 10));
        assertThrows(IllegalArgumentException.class, () -> Offset.of(0, 0));
    }

    @Test
    void equalsAnOffsetOfTheSameStartAndSize() {
        assertEquals(Offset.of(20, 10), Offset.of(20, 10));
        assertEquals(Offset.of(20, 10).hashCode(), Offset.of(20, 10).hashCode());
        assertNotEquals(Offset.of(20, 10), Offset.of(21, 10));
        assertNotEquals(Offset.of(20, 10), Offset.of(20, 5));
        assertNotEquals(Offset.of(20, 10), Page.of(2, 10));
    }
}
