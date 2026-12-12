package org.openl.types.impl;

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
 * Takes a row of a Data table of 1,000 rows by its key, as {@code vehicles[model].price} of a rule does.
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
public class DataTableKeyBenchmark {

    private Object rules;
    private Method price;

    @Setup
    public void setup() throws IOException, ReflectiveOperationException {
        var project = Files.createTempDirectory("data-key-benchmark");
        Files.writeString(project.resolve("Vehicle.md"), """
            ---
            table: Datatype Vehicle
            ---

            | Type   | Name  |
            |--------|-------|
            | String | model |
            | Double | price |
            """);
        var data = new StringBuilder("""
            ---
            table: Data Vehicle vehicles
            ---

            | model | price |
            |-------|-------|
            | Model | Price |
            """);
        for (var row = 0; row < 1000; row++) {
            data.append("| Model%d | %d.5 |%n".formatted(row, row));
        }
        Files.writeString(project.resolve("vehicles.md"), data.toString());
        Files.writeString(project.resolve("price.md"), """
            ---
            table: Spreadsheet Double price(String model)
            ---

            | Step  | Formula                 |
            |-------|-------------------------|
            | Price | = vehicles[model].price |
            """);
        var factory = new RulesEngineFactory<>(project.toString());
        factory.setExecutionMode(true);
        rules = factory.newEngineInstance();
        price = rules.getClass().getMethod("price", String.class);
    }

    @Benchmark
    public Object rowInTheMiddle() throws ReflectiveOperationException {
        return price.invoke(rules, "Model500");
    }

    @Benchmark
    public Object lastRow() throws ReflectiveOperationException {
        return price.invoke(rules, "Model999");
    }
}
