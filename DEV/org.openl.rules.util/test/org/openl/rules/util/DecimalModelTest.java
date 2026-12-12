package org.openl.rules.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

class DecimalModelTest {

    private static final BigDecimal MAX = new BigDecimal(Double.MAX_VALUE);
    private static final BigDecimal HALF_ULP = new BigDecimal(Math.ulp(Double.MAX_VALUE)).divide(BigDecimal.TWO);

    @Test
    void aQuotientFromHalfwayAboveTheLargestDoubleIsAnInfinity() {
        var overflow = MAX.add(HALF_ULP);
        assertEquals(Double.POSITIVE_INFINITY, DecimalModel.quotient(overflow, BigDecimal.ONE));
        assertEquals(Double.NEGATIVE_INFINITY, DecimalModel.quotient(overflow.negate(), BigDecimal.ONE));
        assertEquals(Double.POSITIVE_INFINITY, DecimalModel.quotient(overflow.multiply(BigDecimal.TEN), BigDecimal.TEN));
    }

    @Test
    void aQuotientJustBelowHalfwayIsTheLargestDouble() {
        var below = MAX.add(HALF_ULP).subtract(BigDecimal.ONE);
        assertEquals(Double.MAX_VALUE, DecimalModel.quotient(below, BigDecimal.ONE));
        assertEquals(-Double.MAX_VALUE, DecimalModel.quotient(below, BigDecimal.ONE.negate()));
    }
}
