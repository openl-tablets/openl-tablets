package org.openl.domain;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;

import org.junit.jupiter.api.Test;

/** Checks that a domain gives its values as an array of the given type. */
class DomainToArrayTest {

    @Test
    void givesTheValuesInTheOrderOfTheDomain() {
        var domain = new EnumDomain<>(new String[]{"North", "South", "East", "South"});

        assertArrayEquals(new String[]{"North", "South", "East"}, (String[]) domain.toArray(String.class));
        assertNotSame(domain.toArray(String.class), domain.toArray(String.class));
    }

    @Test
    void changingDatesInAnArrayLeavesTheDomainUnchanged() {
        var domain = new EnumDomain<>(new Date[]{date(30), null, date(31)});
        var values = (Date[]) domain.toArray(Date.class);
        values[0].setTime(0);
        domain.getAllObjects()[2].setTime(0);

        assertArrayEquals(new Date[]{date(30), null, date(31)}, domain.getAllObjects());
    }

    @Test
    void givesAnArrayOfAPrimitiveType() {
        assertArrayEquals(new int[]{3, 1, 2}, (int[]) new EnumDomain<>(new Integer[]{3, 1, 2}).toArray(int.class));
    }

    @Test
    void anEmptyDomainGivesAnEmptyArray() {
        assertArrayEquals(new String[0], (String[]) new EnumDomain<>(new String[0]).toArray(String.class));
        assertArrayEquals(new int[0], (int[]) new IntRangeDomain(2, 1).toArray(int.class));
        assertArrayEquals(new Date[0], (Date[]) new DateRangeDomain(date(31), date(1)).toArray(Date.class));
        assertArrayEquals(new Date[0], (Date[]) new DateRangeDomain(date(31), date(30)).toArray(Date.class));
    }

    @Test
    void aRangeGivesItsValues() {
        assertArrayEquals(new Integer[]{-1, 0, 1}, (Integer[]) new IntRangeDomain(-1, 1).toArray(Integer.class));
        assertArrayEquals(new Date[]{date(30), date(31)},
                (Date[]) new DateRangeDomain(date(30), date(31)).toArray(Date.class));
    }

    @Test
    void anUnlimitedRangeFitsNoArray() {
        var unlimited = new IntRangeDomain(Integer.MIN_VALUE, Integer.MAX_VALUE);

        assertThrows(ArithmeticException.class, () -> unlimited.toArray(int.class));
    }

    private static Date date(int dayOfDecember) {
        return Date.from(LocalDate.of(2026, 12, dayOfDecember).atStartOfDay(ZoneId.systemDefault()).toInstant());
    }
}
