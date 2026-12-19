package org.openl.rules.dt;

import java.io.IOException;
import java.nio.file.Files;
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
 * Calls a decision table of two return columns, whose second column calls another rule: once for a rule whose first
 * column gives the result, and once for a rule that has only the second one.
 *
 * <p>Run it with the JMH annotation processor on the test class path; {@code -prof gc} adds the allocation.
 *
 * @author Yury Molchan
 */
@State(Scope.Thread)
@Fork(value = 1)
@Warmup(iterations = 4, time = 1)
@Measurement(iterations = 5, time = 1)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class SeveralReturnColumnsBenchmark {

    /** The rules of the benchmark. */
    public interface Rules {
        Double rate(Integer age);
    }

    private Rules rules;

    @Setup
    public void setup() throws IOException {
        var project = Files.createTempDirectory("several-returns-benchmark");
        var table = new StringBuilder("""
            ---
            table: Rules Double rate(Integer age)
            ---

            | C1              | RET1         | RET2                 |
            |-----------------|--------------|----------------------|
            | age < limit     | rate         | fallback(age, level) |
            | Integer limit   | Double rate  | Integer level        |
            | Age             | Rate         | Fallback             |
            """);
        for (var band = 1; band <= 10; band++) {
            // the bands of the old have no rate of their own
            table.append("| %d | %s | %d |%n".formatted(band * 10, band <= 5 ? band + ".5" : "", band));
        }
        Files.writeString(project.resolve("rate.md"), table);
        Files.writeString(project.resolve("fallback.md"), """
            ---
            table: Spreadsheet Double fallback(Integer age, Integer level)
            ---

            | Step   | Value                 |
            |--------|-----------------------|
            | Base   | `= age * 0.1`         |
            | Load   | `= level * 1.5`       |
            | Result | `= $Base + $Load`     |
            """);
        var factory = new RulesEngineFactory<>(project.toString(), Rules.class);
        factory.setExecutionMode(true);
        rules = factory.newEngineInstance();
    }

    @Benchmark
    public Object firstColumnReturns() {
        return rules.rate(25);
    }

    @Benchmark
    public Object secondColumnReturns() {
        return rules.rate(75);
    }
}
