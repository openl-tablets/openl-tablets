package org.openl.studio.common.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Period;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PeriodsTest {

    @ParameterizedTest
    @CsvSource({
            "90d, P90D",
            "2w, P14D",
            "6m, P6M",
            "1y, P1Y",
            "1Y6M, P1Y6M",
            "P1Y6M, P1Y6M",
            "p2w, P14D",
            "' 30D ', P30D"})
    void readsAPeriod(String text, String period) {
        assertEquals(Period.parse(period), Periods.parse(text));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void readsNoPeriodFromAnEmptyText(String text) {
        assertNull(Periods.parse(text));
        assertNull(Periods.parse(null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"6", "days", "P", "PT5M", "1.5y", "d90"})
    void refusesATextThatIsNoPeriod(String text) {
        var e = assertThrows(IllegalArgumentException.class, () -> Periods.parse(text));

        assertEquals("'%s' is no period: write it as 90d, 2w, 6m, 1y or P1Y6M.".formatted(text), e.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0d", "-1m", "P0Y", "1y-12m"})
    void refusesAPeriodThatIsNotLongerThanZero(String text) {
        var e = assertThrows(IllegalArgumentException.class, () -> Periods.parse(text));

        assertEquals("'%s' is not longer than zero.".formatted(text), e.getMessage());
    }
}
