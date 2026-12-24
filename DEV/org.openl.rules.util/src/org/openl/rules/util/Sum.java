package org.openl.rules.util;

import static org.openl.rules.util.Statistics.process;

import java.math.BigDecimal;
import java.math.BigInteger;

import org.openl.rules.annotations.Pure;
import org.openl.rules.util.Statistics.Result;

/**
 * Sum functions for different types of numbers.
 *
 * <p>A sum of whole numbers beyond the range of its result type, {@code Integer} or {@code Long}, wraps around
 * without an error, as {@code +} of Java does.
 */
@Pure
public final class Sum {

    private Sum() {
        // Utility class
    }

    /**
     * Returns the sum of values, computed with the decimals the numbers show, a computed number as its double, and
     * rounded once.
     */
    public static <T extends Number> Double sum(T... values) {
        return DecimalSums.sum(values);
    }

    /**
     * Returns the sum of values, computed with the decimals the numbers show, a computed number as its double, and
     * rounded once.
     */
    public static Double sum(Double... values) {
        return DecimalSums.sum(values);
    }

    /**
     * Returns the sum of values.
     */
    public static Float sum(Float... values) {
        if (values == null) {
            return null;
        }
        // A total kept as a primitive: a boxed one makes a new number for every element
        var total = 0f;
        var found = false;
        for (var value : values) {
            if (value != null) {
                total = found ? total + value : value;
                found = true;
            }
        }
        return found ? total : null;
    }

    /**
     * Returns the sum of values.
     */
    public static Long sum(Long... values) {
        if (values == null) {
            return null;
        }
        // A total kept as a primitive: a boxed one makes a new number for every element
        var total = 0L;
        var found = false;
        for (var value : values) {
            if (value != null) {
                total = found ? total + value : value;
                found = true;
            }
        }
        return found ? total : null;
    }

    /**
     * Returns the sum of values.
     */
    public static Integer sum(Integer... values) {
        if (values == null) {
            return null;
        }
        // A total kept as a primitive: a boxed one makes a new number for every element
        var total = 0;
        var found = false;
        for (var value : values) {
            if (value != null) {
                total = found ? total + value : value;
                found = true;
            }
        }
        return found ? total : null;
    }

    /**
     * Returns the sum of values.
     */
    public static Integer sum(Short... values) {
        if (values == null) {
            return null;
        }
        // A total kept as a primitive: a boxed one makes a new number for every element
        var total = 0;
        var found = false;
        for (var value : values) {
            if (value != null) {
                total = found ? total + value : value;
                found = true;
            }
        }
        return found ? total : null;
    }

    /**
     * Returns the sum of values.
     */
    public static Integer sum(Byte... values) {
        if (values == null) {
            return null;
        }
        // A total kept as a primitive: a boxed one makes a new number for every element
        var total = 0;
        var found = false;
        for (var value : values) {
            if (value != null) {
                total = found ? total + value : value;
                found = true;
            }
        }
        return found ? total : null;
    }

    /**
     * Returns the sum of values.
     */
    public static BigDecimal sum(BigDecimal... values) {
        return process(values, new Result<>() {
            @Override
            public void processNonNull(BigDecimal value) {
                current = current == null ? value : current.add(value);
            }
        });
    }

    /**
     * Returns the sum of values.
     */
    public static BigInteger sum(BigInteger... values) {
        return process(values, new Result<>() {
            @Override
            public void processNonNull(BigInteger value) {
                current = current == null ? value : current.add(value);
            }
        });
    }
}
