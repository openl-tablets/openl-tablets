package org.openl.rules.util;

import java.math.RoundingMode;
import java.util.SplittableRandom;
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
import org.openjdk.jmh.infra.Blackhole;

/**
 * Rounds amounts of money computed by rules to cents, as rating rules do.
 *
 * <p>Run it with the JMH annotation processor on the test class path; {@code -prof gc} adds the allocation.
 *
 * @author Yury Molchan
 */
@State(Scope.Thread)
@Fork(value = 2)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class RoundBenchmark {

    private final Double[] amounts = new Double[1024];
    private final Double[] cents = new Double[1024];

    public RoundBenchmark() {
        var random = new SplittableRandom(7);
        for (var i = 0; i < amounts.length; i++) {
            amounts[i] = random.nextDouble(0, 10_000) * 1.07;
            cents[i] = Math.rint(amounts[i] * 100) / 100;
        }
    }

    @Benchmark
    public void roundToCents(Blackhole blackhole) {
        for (var amount : amounts) {
            blackhole.consume(Round.round(amount, 2));
        }
    }

    @Benchmark
    public void roundCentsToCents(Blackhole blackhole) {
        for (var amount : cents) {
            blackhole.consume(Round.round(amount, 2));
        }
    }

    @Benchmark
    public void roundToCentsHalfEven(Blackhole blackhole) {
        for (var amount : amounts) {
            blackhole.consume(Round.round(amount, 2, RoundingMode.HALF_EVEN));
        }
    }
}
