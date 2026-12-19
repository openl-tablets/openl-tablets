package org.openl.types.java;

import java.util.ArrayList;
import java.util.concurrent.TimeUnit;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Threads;
import org.openjdk.jmh.annotations.Warmup;

/**
 * Looks up the OpenL type of a Java class, as the engine does when it binds a method call and when it finds the type
 * of a value at run time, from one thread and from eight threads at once.
 *
 * <p>Run it with the JMH annotation processor on the test class path; {@code -prof gc} adds the allocation.
 *
 * @author Yury Molchan
 */
@State(Scope.Benchmark)
@Fork(value = 1)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class JavaOpenClassLookupBenchmark {

    @Benchmark
    public Object commonClass() {
        return JavaOpenClass.getOpenClass(String.class);
    }

    @Benchmark
    public Object otherClass() {
        return JavaOpenClass.getOpenClass(ArrayList.class);
    }

    /** A class of the engine or of a project: its type is kept with the class. */
    @Benchmark
    public Object projectClass() {
        return JavaOpenClass.getOpenClass(JavaOpenClassLookupBenchmark.class);
    }

    @Benchmark
    @Threads(8)
    public Object projectClassFromEightThreads() {
        return JavaOpenClass.getOpenClass(JavaOpenClassLookupBenchmark.class);
    }

    @Benchmark
    @Threads(8)
    public Object otherClassFromEightThreads() {
        return JavaOpenClass.getOpenClass(ArrayList.class);
    }
}
