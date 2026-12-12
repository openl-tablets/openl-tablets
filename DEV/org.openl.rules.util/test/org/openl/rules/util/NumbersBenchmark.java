package org.openl.rules.util;

import java.util.concurrent.TimeUnit;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/**
 * Writes a number as a text and reads a text as a number, as {@code toString} and {@code toNumber} of a rule do.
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
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class NumbersBenchmark {

    private Double premium = 1234.56;
    private Double count = 1200.0;
    private String text = "1,234.50";

    @Benchmark
    public String numberAsText() {
        return Numbers.toString(premium);
    }

    @Benchmark
    public String wholeNumberAsText() {
        return Numbers.toString(count);
    }

    @Benchmark
    public Number textAsNumber() {
        return Strings.toNumber(text);
    }
}
