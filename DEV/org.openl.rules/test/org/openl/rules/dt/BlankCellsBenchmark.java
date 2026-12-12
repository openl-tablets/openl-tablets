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
 * Finds a rate among 5,000 rules of three conditions compared for equality. In {@code blank} each condition has no
 * value in 40% of the rules, as a table of exceptions to a general rule has; in {@code filled} every cell has one.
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
public class BlankCellsBenchmark {

    private static final int RULES = 5000;

    private Object rules;
    private Method blank;
    private Method filled;

    @Setup
    public void setup() throws IOException, ReflectiveOperationException {
        var project = Files.createTempDirectory("blank-cells-benchmark");
        Files.writeString(project.resolve("blank.md"), table("blank", 40));
        Files.writeString(project.resolve("filled.md"), table("filled", 0));
        var factory = new RulesEngineFactory<>(project.toString());
        factory.setExecutionMode(true);
        rules = factory.newEngineInstance();
        blank = rules.getClass().getMethod("blank", String.class, String.class, Integer.class);
        filled = rules.getClass().getMethod("filled", String.class, String.class, Integer.class);
    }

    private static String table(String name, int blankPercent) {
        var table = new StringBuilder("""
            ---
            table: SmartRules Double %s(String state, String type, Integer code)
            ---

            | State | Type | Code | Rate |
            |-------|------|------|------|
            """.formatted(name));
        var random = new SplittableRandom(7);
        for (var rule = 0; rule < RULES; rule++) {
            var state = random.nextInt(100) < blankPercent ? "" : "S" + random.nextInt(50);
            var type = random.nextInt(100) < blankPercent ? "" : "T" + random.nextInt(20);
            var code = random.nextInt(100) < blankPercent ? "" : String.valueOf(random.nextInt(100));
            table.append("| %s | %s | %s | %d.5 |%n".formatted(state, type, code, rule));
        }
        return table.toString();
    }

    @Benchmark
    public Object blank() throws ReflectiveOperationException {
        return blank.invoke(rules, "S7", "T3", 42);
    }

    @Benchmark
    public Object filled() throws ReflectiveOperationException {
        return filled.invoke(rules, "S7", "T3", 42);
    }
}
