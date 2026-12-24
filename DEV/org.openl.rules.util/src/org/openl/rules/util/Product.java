package org.openl.rules.util;

import static org.openl.rules.util.Statistics.process;

import java.math.BigDecimal;
import java.math.BigInteger;

import org.openl.rules.annotations.Pure;
import org.openl.rules.util.Statistics.Result;

/**
 * Product functions for different types of numbers.
 *
 * <p>A product of {@code Long} numbers beyond the {@code Long} range wraps around without an error, as {@code *} of
 * Java does.
 */
@Pure
public final class Product {

    private Product() {
        // Utility class
    }

    /**
     * Returns the product of values, computed with the decimals the numbers show, a computed number as its double, and
     * rounded once.
     */
    public static <T extends Number> Double product(T... values) {
        return DecimalSums.product(values);
    }

    /**
     * Returns the product of values, computed with the decimals the numbers show, a computed number as its double, and
     * rounded once.
     */
    public static Double product(Double... values) {
        return DecimalSums.product(values);
    }

    /**
     * Returns the product of values.
     */
    public static Long product(Long... values) {
        if (values == null) {
            return null;
        }
        // A total kept as a primitive: a boxed one makes a new number for every element
        var total = 1L;
        var found = false;
        for (var value : values) {
            if (value != null) {
                total = found ? total * value : value;
                found = true;
            }
        }
        return found ? total : null;
    }

    /**
     * Returns the product of values.
     */
    public static BigDecimal product(BigDecimal... values) {
        return process(values, new Result<>() {
            @Override
            public void processNonNull(BigDecimal value) {
                current = current == null ? value : current.multiply(value);
            }
        });
    }

    /**
     * Returns the product of values.
     */
    public static BigInteger product(BigInteger... values) {
        return process(values, new Result<>() {
            @Override
            public void processNonNull(BigInteger value) {
                current = current == null ? value : current.multiply(value);
            }
        });
    }
}
