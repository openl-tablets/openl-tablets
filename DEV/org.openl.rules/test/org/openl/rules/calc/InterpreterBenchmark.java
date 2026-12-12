package org.openl.rules.calc;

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
 * Runs the steps of a Spreadsheet, calls of one rule from another, a rule for each element of an array and the
 * selection, the transformation and the ordering of an array, as the formulas of a project do.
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
public class InterpreterBenchmark {

    private Object rules;
    private Method nothing;
    private Method steps;
    private Method calls;
    private Method wholeResult;
    private Method forEach;
    private Method select;
    private Method transform;
    private Method order;
    private final Double[] numbers = new Double[1000];

    @Setup
    public void setup() throws IOException, ReflectiveOperationException {
        var project = Files.createTempDirectory("interpreter-benchmark");
        var steps5 = new StringBuilder(sheet("Double steps(Double a)", "S0", "= a + 1.0"));
        var calls10 = new StringBuilder(sheet("Double calls(Double a)", "S0", "= one(a)"));
        for (var i = 1; i < 10; i++) {
            if (i < 5) {
                steps5.append("| S%d | = $S%d + 1.0 |%n".formatted(i, i - 1));
            }
            calls10.append("| S%d | = one($S%d) |%n".formatted(i, i - 1));
        }
        Files.writeString(project.resolve("nothing.md"), sheet("Double nothing(Double a)", "S0", "= a"));
        Files.writeString(project.resolve("steps.md"), steps5.toString());
        Files.writeString(project.resolve("wholeResult.md"),
                steps5.toString().replace("Double steps(", "SpreadsheetResult wholeResult("));
        Files.writeString(project.resolve("one.md"), sheet("Double one(Double a)", "S0", "= a + 1.0"));
        Files.writeString(project.resolve("calls.md"), calls10.toString());
        Files.writeString(project.resolve("forEach.md"), sheet("Double[] forEach(Double[] a)", "S0", "= one(a)"));
        Files.writeString(project.resolve("select.md"), sheet("Double[] select(Double[] a)", "S0", "= a[(x) select all having x > 500.0]"));
        Files.writeString(project.resolve("transform.md"), sheet("Double[] transform(Double[] a)", "S0", "= a[(x) transform to x + 1.0]"));
        Files.writeString(project.resolve("order.md"), sheet("Double[] order(Double[] a)", "S0", "= a[(x) order by x]"));
        var factory = new RulesEngineFactory<>(project.toString());
        factory.setExecutionMode(true);
        rules = factory.newEngineInstance();
        nothing = rules.getClass().getMethod("nothing", Double.class);
        steps = rules.getClass().getMethod("steps", Double.class);
        calls = rules.getClass().getMethod("calls", Double.class);
        wholeResult = rules.getClass().getMethod("wholeResult", Double.class);
        forEach = rules.getClass().getMethod("forEach", Double[].class);
        select = rules.getClass().getMethod("select", Double[].class);
        transform = rules.getClass().getMethod("transform", Double[].class);
        order = rules.getClass().getMethod("order", Double[].class);
        var random = new java.util.SplittableRandom(7);
        for (var i = 0; i < numbers.length; i++) {
            numbers[i] = (double) random.nextInt(1000);
        }
    }

    private static String sheet(String header, String step, String formula) {
        return """
            ---
            table: Spreadsheet %s
            ---

            | Step | Formula |
            |------|---------|
            | %s | %s |
            """.formatted(header, step, formula);
    }

    @Benchmark
    public Object nothing() throws ReflectiveOperationException {
        return nothing.invoke(rules, 1.5);
    }

    @Benchmark
    public Object fiveSteps() throws ReflectiveOperationException {
        return steps.invoke(rules, 1.5);
    }

    @Benchmark
    public Object fiveStepsAsAResult() throws ReflectiveOperationException {
        return wholeResult.invoke(rules, 1.5);
    }

    @Benchmark
    public Object tenCalls() throws ReflectiveOperationException {
        return calls.invoke(rules, 1.5);
    }

    @Benchmark
    public Object ruleForEachOf1000() throws ReflectiveOperationException {
        return forEach.invoke(rules, (Object) numbers);
    }

    @Benchmark
    public Object selectOf1000() throws ReflectiveOperationException {
        return select.invoke(rules, (Object) numbers);
    }

    @Benchmark
    public Object transformOf1000() throws ReflectiveOperationException {
        return transform.invoke(rules, (Object) numbers);
    }

    @Benchmark
    public Object orderOf1000() throws ReflectiveOperationException {
        return order.invoke(rules, (Object) numbers);
    }
}
