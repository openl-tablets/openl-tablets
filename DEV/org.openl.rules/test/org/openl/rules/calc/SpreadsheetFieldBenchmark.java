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
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;

import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.types.IOpenField;

/**
 * Reads a step of 64 results of a spreadsheet, as a rule reading {@code quotes.$Total} does.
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
public class SpreadsheetFieldBenchmark {

    private static final String[] STEPS = {"Base", "Discount", "Fee", "Tax", "Total"};
    private static final String[] VALUE = {"Value"};

    private IOpenField total;
    private final SpreadsheetResult[] quotes = new SpreadsheetResult[64];

    @Setup
    public void setup() throws IOException {
        var project = Files.createTempDirectory("field-benchmark");
        var table = new StringBuilder("""
            ---
            table: Spreadsheet SpreadsheetResult quote(Double base)
            ---

            | Step | Value |
            |------|-------|
            """);
        for (var step : STEPS) {
            table.append("| %s | `= base` |%n".formatted(step));
        }
        Files.writeString(project.resolve("quote.md"), table);
        var compiled = new RulesEngineFactory<>(project.toString()).getCompiledOpenClass();
        total = compiled.getOpenClass().getTypes().stream()
                .filter(type -> type.getName().equals("SpreadsheetResultquote"))
                .findFirst()
                .orElseThrow()
                .getField("$Value$Total");
        var coordinates = SpreadsheetResult.buildFieldsCoordinates2(VALUE, STEPS, VALUE, STEPS);
        for (var i = 0; i < quotes.length; i++) {
            var cells = new Object[STEPS.length][];
            for (var j = 0; j < cells.length; j++) {
                cells[j] = new Object[]{i * 10.0 + j};
            }
            quotes[i] = new SpreadsheetResult(cells, STEPS, VALUE, STEPS, VALUE, coordinates);
        }
    }

    @Benchmark
    public void readTotals(Blackhole blackhole) {
        for (var quote : quotes) {
            blackhole.consume(total.get(quote, null));
        }
    }
}
