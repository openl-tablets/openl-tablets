package org.openl.rules.calc;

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
import org.openjdk.jmh.annotations.Threads;
import org.openjdk.jmh.annotations.Warmup;

import org.openl.rules.runtime.RulesEngineFactory;

/**
 * Converts the result of a Spreadsheet of 50 steps to its bean, as OpenL Rule Services does for every response: a
 * result whose steps hold numbers and one whose steps of a Datatype are empty, on one thread and on eight.
 *
 * <p>Run it with the JMH annotation processor on the test class path; {@code -prof gc} adds the allocation.
 *
 * @author Yury Molchan
 */
@State(Scope.Benchmark)
@Fork(value = 1)
@Warmup(iterations = 4, time = 1)
@Measurement(iterations = 5, time = 1)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class SpreadsheetResultBeanBenchmark {

    private static final int STEPS = 50;

    private SpreadsheetResult numbers;
    private SpreadsheetResult empty;
    private CustomSpreadsheetResultOpenClass numbersType;
    private CustomSpreadsheetResultOpenClass emptyType;

    @Setup
    public void setup() throws IOException, ReflectiveOperationException {
        var project = Files.createTempDirectory("result-bean-benchmark");
        Files.writeString(project.resolve("policy.md"), """
            ---
            table: Datatype Policy
            ---

            | Type   | Name   |
            |--------|--------|
            | String | number |
            """);
        Files.writeString(project.resolve("numbers.md"), sheet("numbers(Double a, Policy p)", "a"));
        Files.writeString(project.resolve("empty.md"), sheet("empty(Double a, Policy p)", "p"));
        var factory = new RulesEngineFactory<>(project.toString());
        factory.setExecutionMode(true);
        var rules = factory.newEngineInstance();
        var policy = rules.getClass().getClassLoader().loadClass("org.openl.generated.beans.Policy");
        numbers = (SpreadsheetResult) rules.getClass()
                .getMethod("numbers", Double.class, policy)
                .invoke(rules, 1.5, null);
        empty = (SpreadsheetResult) rules.getClass().getMethod("empty", Double.class, policy).invoke(rules, 1.5, null);
        numbersType = numbers.getCustomSpreadsheetResultOpenClass();
        emptyType = empty.getCustomSpreadsheetResultOpenClass();
    }

    private static String sheet(String header, String value) {
        var table = new StringBuilder("""
            ---
            table: Spreadsheet SpreadsheetResult %s
            ---

            | Step | Formula |
            |------|---------|
            """.formatted(header));
        for (var i = 0; i < STEPS; i++) {
            table.append("| S%d | = %s |%n".formatted(i, value));
        }
        return table.toString();
    }

    @Benchmark
    public Object beanOfNumbers() {
        return numbersType.createBean(numbers, null);
    }

    @Benchmark
    public Object beanOfEmptySteps() {
        return emptyType.createBean(empty, null);
    }

    @Benchmark
    @Threads(8)
    public Object beanOfEmptyStepsBy8Threads() {
        return emptyType.createBean(empty, null);
    }
}
