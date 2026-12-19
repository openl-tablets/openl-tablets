package org.openl.rules.helpers;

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
 * Takes the values of a vocabulary of 50 texts with {@code getValues}: as the result of a rule, and to look a text up
 * among them.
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
public class VocabularyValuesBenchmark {

    /** The rules of the benchmark. */
    public interface Rules {
        String[] all();

        Boolean known(String code);
    }

    private Rules rules;

    @Setup
    public void setup() throws IOException {
        var project = Files.createTempDirectory("vocabulary-values-benchmark");
        var vocabulary = new StringBuilder("---\ntable: Datatype Code <String>\n---\n\n| C0 |\n|----|\n");
        for (var i = 1; i < 50; i++) {
            vocabulary.append("| C%d |%n".formatted(i));
        }
        Files.writeString(project.resolve("Code.md"), vocabulary);
        Files.writeString(project.resolve("all.md"), sheet("String[] all()", "= getValues(Code)"));
        Files.writeString(project.resolve("known.md"),
                sheet("Boolean known(String code)", "= contains(getValues(Code), code)"));
        var factory = new RulesEngineFactory<>(project.toString(), Rules.class);
        factory.setExecutionMode(true);
        rules = factory.newEngineInstance();
    }

    private static String sheet(String header, String formula) {
        return """
            ---
            table: Spreadsheet %s
            ---

            | Step   | Value  |
            |--------|--------|
            | Result | `%s`   |
            """.formatted(header, formula);
    }

    @Benchmark
    public Object valuesAsAResult() {
        return rules.all();
    }

    @Benchmark
    public Object lookUpAmongValues() {
        return rules.known("C25");
    }
}
