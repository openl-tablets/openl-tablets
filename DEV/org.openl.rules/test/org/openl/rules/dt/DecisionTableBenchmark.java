package org.openl.rules.dt;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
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

import org.openl.rules.runtime.RulesEngineFactory;

/**
 * Rates 64 drivers by a decision table of an age band and a state, in one call of a spreadsheet, as rating rules do.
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
public class DecisionTableBenchmark {

    private static final String[] STATES = {"CA", "NY", "TX", "FL", "WA", "OR"};

    private Object rules;
    private Method total;
    private final Integer[] ages = new Integer[64];

    @Setup
    public void setup() throws IOException, ReflectiveOperationException {
        var project = Files.createTempDirectory("dt-benchmark");
        var table = new StringBuilder("""
            ---
            table: SmartRules Double rate(Integer age, String state)
            merges: [A1:B1]
            ---

            | Age |    | State | Rate |
            |-----|----|-------|------|
            """);
        for (var band = 0; band < 10; band++) {
            for (var state : STATES) {
                table.append("| %d | %d | %s | %d.5 |%n".formatted(16 + band * 6, 21 + band * 6, state, band * 7));
            }
        }
        Files.writeString(project.resolve("rate.md"), table);
        Files.writeString(project.resolve("total.md"), """
            ---
            table: Spreadsheet Double total(Integer[] ages, String state)
            ---

            | Step  | Value                        |
            |-------|------------------------------|
            | Total | `= sum(rate(ages, state))`   |
            """);
        var factory = new RulesEngineFactory<>(project.toString());
        rules = factory.newEngineInstance();
        total = rules.getClass().getMethod("total", Integer[].class, String.class);
        var random = new SplittableRandom(5);
        for (var i = 0; i < ages.length; i++) {
            ages[i] = 16 + random.nextInt(60);
        }
    }

    @Benchmark
    public Object rateDrivers() throws ReflectiveOperationException {
        return total.invoke(rules, ages, "TX");
    }
}
