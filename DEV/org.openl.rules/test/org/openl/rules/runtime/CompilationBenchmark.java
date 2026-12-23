package org.openl.rules.runtime;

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

/**
 * Compiles a project of datatypes, Spreadsheets and decision tables that call each other, the functions of the rules
 * library and the methods of Java classes, as the modules of a project do, and a project of Spreadsheets that return
 * the results of each other.
 *
 * <p>Run it with the JMH annotation processor on the test class path; {@code -prof gc} adds the allocation.
 *
 * @author Yury Molchan
 */
@State(Scope.Thread)
@Fork(value = 1)
@Warmup(iterations = 6, time = 2)
@Measurement(iterations = 6, time = 2)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
public class CompilationBenchmark {

    private static final int TYPES = 40;
    private static final int SHEETS = 300;
    private static final int TABLES = 60;

    private String project;
    private String chainedResults;

    @Setup
    public void setup() throws IOException {
        var folder = Files.createTempDirectory("compilation-benchmark");
        for (var i = 0; i < TYPES; i++) {
            Files.writeString(folder.resolve("Type%d.md".formatted(i)), type(i));
        }
        for (var i = 0; i < SHEETS; i++) {
            Files.writeString(folder.resolve("calc%d.md".formatted(i)), sheet(i));
        }
        for (var i = 0; i < TABLES; i++) {
            Files.writeString(folder.resolve("rate%d.md".formatted(i)), table(i));
        }
        project = folder.toString();

        var chained = Files.createTempDirectory("compilation-benchmark-results");
        for (var i = 0; i < SHEETS; i++) {
            Files.writeString(chained.resolve("result%d.md".formatted(i)), resultSheet(i));
        }
        chainedResults = chained.toString();
    }

    /** A Spreadsheet that returns all its steps, one of them the result of the Spreadsheet before it. */
    private static String resultSheet(int i) {
        var text = new StringBuilder("""
            ---
            table: Spreadsheet SpreadsheetResult result%d(Double base, Integer age)
            ---

            | Step | Formula |
            |------|---------|
            | Amount%d | = base * age |
            | Rounded | = round($Amount%d, 2) |
            | Limit | = max($Rounded, 100.0) + abs(base) |
            """.formatted(i, i, i));
        if (i > 0) {
            text.append("| Previous | = result%d(base, age) |%n".formatted(i - 1));
        }
        return text.append("| Total | = $Limit * 2 |\n").toString();
    }

    private static String type(int i) {
        var text = new StringBuilder("""
            ---
            table: Datatype Type%d
            ---

            | Type   | Name  |
            |--------|-------|
            | String | name |
            | Double | amount |
            | Integer | count |
            | Date | since |
            | Double[] | factors |
            | Boolean | active |
            """.formatted(i));
        if (i > 0) {
            text.append("| Type%d | parent |%n".formatted(i - 1));
            text.append("| Type%d[] | children |%n".formatted(i / 2));
        }
        return text.toString();
    }

    private static String sheet(int i) {
        var type = i % TYPES;
        var text = new StringBuilder("""
            ---
            table: Spreadsheet Double calc%d(Type%d policy, Double base, Integer age)
            ---

            | Step | Formula |
            |------|---------|
            | Amount | = policy.amount * base |
            | Rounded | = round($Amount, 2) |
            | Limit | = max($Rounded, 100.0) + abs(base) |
            | Text | = policy.name + toString(age) |
            | Known | = contains(policy.name, "A") and isNotEmpty(policy.factors) |
            | Factors | = sum(policy.factors) + length(policy.factors) |
            | Rate | = rate%d(age, policy.name) |
            | Total | = $Limit * $Rate + $Factors |
            """.formatted(i, type, i % TABLES));
        if (i > 0) {
            text.append("| Previous | = calc%d(new Type%d(), base, age) |%n".formatted(i - 1, (i - 1) % TYPES));
            text.append("| Result | = $Total + $Previous |\n");
        } else {
            text.append("| Result | = $Total |\n");
        }
        return text.toString();
    }

    private static String table(int i) {
        var text = new StringBuilder("""
            ---
            table: SmartRules Double rate%d(Integer age, String name)
            ---

            | Age | Name | Rate |
            |-----|------|------|
            """.formatted(i));
        for (var row = 0; row < 20; row++) {
            text.append("| %d-%d | N%d | %d.5 |%n".formatted(row * 5, row * 5 + 4, row % 4, row + i));
        }
        text.append("| | | 1.0 |\n");
        return text.toString();
    }

    @Benchmark
    public Object compile() {
        return compile(project);
    }

    /**
     * Compiles Spreadsheets whose results hold the results of each other. The types of such results are combined
     * into new types, whose steps hold combined types again.
     */
    @Benchmark
    public Object compileChainedResults() {
        return compile(chainedResults);
    }

    private static Object compile(String project) {
        var factory = new RulesEngineFactory<>(project);
        factory.setExecutionMode(true);
        return factory.getCompiledOpenClass().getOpenClass();
    }

}
