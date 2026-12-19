package org.openl.rules.method;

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

import org.openl.rules.context.DefaultRulesRuntimeContext;
import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.runtime.RulesEngineFactory;

/**
 * Calls one rule from another ten times in each way a call passes its arguments: as they are, converted to the
 * type of the parameter, gathered into the array of a variable parameter, to a rule chosen by a dimension property,
 * and to a decision table whose condition and result are formulas.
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
public class RuleCallBenchmark {

    /** The rules of the benchmark. The dispatched one takes the runtime context that chooses its version. */
    public interface Calls {
        Double plain(Double a);

        Double converted(Integer a);

        Double variable(Double a);

        Double dispatched(IRulesRuntimeContext context, Double a);

        Double table(Double a);
    }

    private Calls rules;
    private final IRulesRuntimeContext auto = new DefaultRulesRuntimeContext();

    @Setup
    public void setup() throws IOException {
        var project = Files.createTempDirectory("rule-call-benchmark");
        Files.writeString(project.resolve("one.md"), sheet("Double one(Double a)", "= a"));
        Files.writeString(project.resolve("first.md"), sheet("Double first(Double[] a)", "= a[0]"));
        Files.writeString(project.resolve("byLob.md"),
                lob("home", "= a") + lob("auto", "= a + 1.0") + lob("life", "= a + 2.0"));
        Files.writeString(project.resolve("band.md"), """
            ---
            table: Rules Double band(Double a)
            ---

            | C1         | RET1    |
            |------------|---------|
            | a >= limit | a + add |
            | Double limit | Double add |
            | Limit      | Result  |
            | 100.0      | 3.0     |
            | 10.0       | 2.0     |
            | 0.0        | 0.0     |
            """);
        Files.writeString(project.resolve("plain.md"), chain("Double plain(Double a)", "one($S%d)", "a"));
        Files.writeString(project.resolve("converted.md"), chain("Double converted(Integer a)", "one(a)", "a"));
        Files.writeString(project.resolve("variable.md"), chain("Double variable(Double a)", "first($S%d, a)", "a"));
        Files.writeString(project.resolve("dispatched.md"),
                chain("Double dispatched(Double a)", "byLob($S%d)", "a"));
        Files.writeString(project.resolve("table.md"), chain("Double table(Double a)", "band($S%d)", "a"));
        var factory = new RulesEngineFactory<>(project.toString(), Calls.class);
        factory.setExecutionMode(true);
        rules = factory.newEngineInstance();
        auto.setLob("auto");
    }

    private static String sheet(String header, String formula) {
        return """
            ---
            table: Spreadsheet %s
            ---

            | Step | Formula |
            |------|---------|
            | S0 | %s |
            """.formatted(header, formula);
    }

    private static String lob(String lob, String formula) {
        return sheet("Double byLob(Double a)", formula)
                .replaceFirst("\n---\n", "\nproperties:\n  lob: " + lob + "\n---\n");
    }

    /** A Spreadsheet of ten steps, each calling a rule with the value of the step before it. */
    private static String chain(String header, String call, String first) {
        var steps = new StringBuilder(sheet(header, "= " + call.replace("$S%d", first)));
        for (var i = 1; i < 10; i++) {
            steps.append("| S%d | = %s |%n".formatted(i, call.formatted(i - 1)));
        }
        return steps.toString();
    }

    @Benchmark
    public Object tenPlainCalls() {
        return rules.plain(1.5);
    }

    @Benchmark
    public Object tenCallsOfConvertedArgument() {
        return rules.converted(7);
    }

    @Benchmark
    public Object tenCallsOfVariableArguments() {
        return rules.variable(1.5);
    }

    @Benchmark
    public Object tenDispatchedCalls() {
        return rules.dispatched(auto, 1.5);
    }

    @Benchmark
    public Object tenDecisionTableCalls() {
        return rules.table(1.5);
    }
}
