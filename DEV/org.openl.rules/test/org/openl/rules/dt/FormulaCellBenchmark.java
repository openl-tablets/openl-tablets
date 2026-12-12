package org.openl.rules.dt;

import java.io.IOException;
import java.lang.reflect.Method;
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
 * Finds a rate among 1,000 rules of a state and a range of ages. In {@code formula} the state of the first rule is
 * written as a formula; in {@code values} every cell is a value.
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
public class FormulaCellBenchmark {

    private Object rules;
    private Method formula;
    private Method values;

    @Setup
    public void setup() throws IOException, ReflectiveOperationException {
        var project = Files.createTempDirectory("formula-cell-benchmark");
        Files.writeString(project.resolve("formula.md"), table("formula", "= \"S\" + 0"));
        Files.writeString(project.resolve("values.md"), table("values", "S0"));
        var factory = new RulesEngineFactory<>(project.toString());
        factory.setExecutionMode(true);
        rules = factory.newEngineInstance();
        formula = rules.getClass().getMethod("formula", String.class, Integer.class);
        values = rules.getClass().getMethod("values", String.class, Integer.class);
    }

    static String table(String name, String firstState) {
        var table = new StringBuilder("""
            ---
            table: SmartRules Double %s(String state, Integer age)
            ---

            | State | Age | Rate |
            |-------|-----|------|
            """.formatted(name));
        for (var rule = 0; rule < 1000; rule++) {
            var state = rule == 0 ? firstState : "S" + rule / 10;
            var age = rule % 10 * 10;
            table.append("| %s | %d-%d | %d.5 |%n".formatted(state, age, age + 9, rule));
        }
        return table.toString();
    }

    @Benchmark
    public Object formula() throws ReflectiveOperationException {
        return formula.invoke(rules, "S57", 42);
    }

    @Benchmark
    public Object values() throws ReflectiveOperationException {
        return values.invoke(rules, "S57", 42);
    }
}
