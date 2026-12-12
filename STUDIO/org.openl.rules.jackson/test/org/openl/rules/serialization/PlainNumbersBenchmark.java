package org.openl.rules.serialization;

import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.ObjectMapper;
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
 * Writes the amounts of a response as JSON, as OpenL Rule Services do.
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
@OutputTimeUnit(TimeUnit.MICROSECONDS)
public class PlainNumbersBenchmark {

    private ObjectMapper mapper;
    private final Double[] amounts = new Double[1024];

    @Setup
    public void setup() throws ClassNotFoundException {
        mapper = new JacksonObjectMapperFactoryBean().createJacksonObjectMapper();
        var random = new SplittableRandom(3);
        for (var i = 0; i < amounts.length; i++) {
            amounts[i] = Math.rint(random.nextDouble(0, 100_000) * 100) / 100;
        }
    }

    @Benchmark
    public byte[] writeAmounts() throws Exception {
        return mapper.writeValueAsBytes(amounts);
    }
}
