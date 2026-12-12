package org.openl.util.math;

import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/**
 * Takes the smallest, the tenth largest and the median of 10,000 numbers, as {@code small}, {@code big} and
 * {@code median} of a rule do.
 *
 * <p>Run it with the JMH annotation processor on the test class path; {@code -prof gc} adds the allocation.
 *
 * @author Yury Molchan
 */
@State(Scope.Thread)
@Fork(value = 1)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
public class MathUtilsBenchmark {

    private final Double[] numbers = new Double[10_000];
    private final int[] wholeNumbers = new int[10_000];

    @Setup
    public void setup() {
        var random = new SplittableRandom(7);
        for (var i = 0; i < numbers.length; i++) {
            numbers[i] = random.nextDouble(100_000);
            wholeNumbers[i] = random.nextInt(100_000);
        }
    }

    @Benchmark
    public Double smallestOfNumbers() {
        return MathUtils.small(numbers, 1);
    }

    @Benchmark
    public Double tenthLargestOfNumbers() {
        return MathUtils.big(numbers, 10);
    }

    @Benchmark
    public Double medianOfNumbers() {
        return MathUtils.median(numbers);
    }

    @Benchmark
    public Integer smallestOfWholeNumbers() {
        return MathUtils.small(wholeNumbers, 1);
    }

    @Benchmark
    public Double medianOfWholeNumbers() {
        return MathUtils.median(wholeNumbers);
    }
}
