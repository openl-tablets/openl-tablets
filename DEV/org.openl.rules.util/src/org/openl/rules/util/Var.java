package org.openl.rules.util;

import static java.math.MathContext.DECIMAL128;

import static org.openl.rules.util.Avg.avg;
import static org.openl.rules.util.Statistics.process;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.function.Function;

import org.openl.rules.annotations.Pure;
import org.openl.rules.util.Statistics.Result;

/**
 * Utility class for calculating variance of numeric arrays.
 *
 * <p>Variance measures how far a set of numbers are spread out from their average value.
 * This class provides both population (varP) and sample (varS) variance calculations.</p>
 *
 * <p>The difference between population and sample variance:
 * <ul>
 *   <li>Population (varP) - uses n as denominator, used when data represents entire population</li>
 *   <li>Sample (varS) - uses (n-1) as denominator, used when data represents a sample of population</li>
 * </ul></p>
 */
@Pure
public final class Var {

    /**
     * Private constructor to prevent instantiation of utility class.
     */
    private Var() {
        //Utility Class
    }

    /**
     * Calculates the sample variance of an array of numbers.
     * Sample variance uses (n-1) as denominator to provide an unbiased estimate of population variance.
     *
     * @param values the array of values(extending Number)
     * @return the sample variance as a Double, or null
     */
    public static <T extends Number> Double varS(T... values) {
        return doubleVariance(values, true);
    }

    /**
     * Calculates the sample variance of an array of numbers.
     * Sample variance uses (n-1) as denominator to provide an unbiased estimate of population variance.
     *
     * @param values the array of Float values
     * @return the sample variance as a Float, or null
     */
    public static Float varS(Float... values) {
        return floatVariance(values, true);
    }

    /**
     * Calculates the sample variance of an array of BigInteger numbers.
     *
     * @param values the array of BigInteger values
     * @return the sample variance as a BigDecimal, or null if:
     * <ul>
     *   <li>Input array is null</li>
     *   <li>Array contains only null values</li>
     *   <li>Array contains only one value</li>
     * </ul>
     */
    public static BigDecimal varS(BigInteger... values) {
        return decimalVariance(values, avg(values), BigDecimal::new, true);
    }

    /**
     * Calculates the sample variance of an array of BigDecimal numbers.
     *
     * @param values the array of BigDecimal values
     * @return the sample variance as a BigDecimal, or null if:
     * <ul>
     *   <li>Input array is null</li>
     *   <li>Array contains only null values</li>
     *   <li>Array contains only one value</li>
     * </ul>
     */
    public static BigDecimal varS(BigDecimal... values) {
        return decimalVariance(values, avg(values), Function.identity(), true);
    }

    /**
     * Calculates the population variance of an array of numbers.
     * Population variance uses n as denominator and is used when the data represents the entire population.
     *
     * @param values the array of values(extending Number)
     * @return the population variance as a Double, or null
     */
    public static <T extends Number> Double varP(T... values) {
        return doubleVariance(values, false);
    }

    /**
     * Calculates the population variance of an array of numbers.
     * Population variance uses n as denominator and is used when the data represents the entire population.
     *
     * @param values the array of Float values
     * @return the population variance as a Float, or null
     */
    public static Float varP(Float... values) {
        return floatVariance(values, false);
    }

    /**
     * Calculates the population variance of an array of BigDecimal numbers.
     *
     * @param values the array of BigDecimal values
     * @return the population variance as a BigDecimal, or null
     */
    public static BigDecimal varP(BigDecimal... values) {
        return decimalVariance(values, avg(values), Function.identity(), false);
    }

    /**
     * Calculates the population variance of an array of BigInteger numbers.
     *
     * @param values the array of BigInteger values
     * @return the population variance as a BigDecimal, or null
     */
    public static BigDecimal varP(BigInteger... values) {
        return decimalVariance(values, avg(values), BigDecimal::new, false);
    }

    // A sample divides by n - 1 and has no variance for one value; a population divides by n and has zero for it.
    private static <T extends Number> Double doubleVariance(T[] values, boolean sample) {
        Double avg = avg(values);
        return avg == null ? null : process(values, new Result<>() {
            @Override
            public void processNonNull(T value) {
                current = variance(value.doubleValue(), avg, current);
            }

            @Override
            public Double result() {
                if (counter <= 1) {
                    return sample ? null : 0.0;
                }
                var divisor = sample ? counter - 1 : counter;
                return current == null ? null : current / divisor;
            }
        });
    }

    private static Float floatVariance(Float[] values, boolean sample) {
        Float avg = avg(values);
        return avg == null ? null : process(values, new Result<>() {
            @Override
            public void processNonNull(Float value) {
                current = variance(value, avg, current);
            }

            @Override
            public Float result() {
                if (counter <= 1) {
                    return sample ? null : 0.0f;
                }
                var divisor = sample ? counter - 1 : counter;
                return current == null ? null : current / divisor;
            }
        });
    }

    private static <T> BigDecimal decimalVariance(T[] values,
                                                  BigDecimal avg,
                                                  Function<T, BigDecimal> toDecimal,
                                                  boolean sample) {
        return avg == null ? null : process(values, new Result<>() {
            @Override
            public void processNonNull(T value) {
                current = variance(toDecimal.apply(value), avg, current);
            }

            @Override
            public BigDecimal result() {
                if (counter <= 1) {
                    return sample ? null : BigDecimal.ZERO;
                }
                var divisor = BigDecimal.valueOf(sample ? counter - 1L : counter);
                return current == null || BigDecimal.ZERO.compareTo(current) == 0 ? current
                        : current.divide(divisor, DECIMAL128);
            }
        });
    }

    private static Double variance(Double value, Double avg, Double current) {
        var tmp = (value - avg);
        tmp *= tmp;
        return current == null ? tmp : current + tmp;
    }

    private static Float variance(Float value, Float avg, Float current) {
        var tmp = (value - avg);
        tmp *= tmp;
        return current == null ? tmp : current + tmp;
    }

    private static BigDecimal variance(BigDecimal value, BigDecimal avg, BigDecimal current) {
        var tmp = value.subtract(avg).pow(2, DECIMAL128);
        return current == null ? tmp : current.add(tmp);
    }
}
