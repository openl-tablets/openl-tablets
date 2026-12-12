package org.openl.rules.helpers;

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

import org.openl.rules.util.Sum;
import org.openl.util.ArrayTool;

/**
 * Compares two arrays of 1,000 numbers and of 500 texts, and sums 1,000 whole numbers, as rules do with the lists
 * of a policy.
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
public class ArraysBenchmark {

    private final int[] numbers = new int[1000];
    private final int[] sameNumbers = new int[1000];
    private final String[] texts = new String[500];
    private final String[] otherTexts = new String[500];
    private final Integer[] integers = new Integer[1000];
    private final Long[] longs = new Long[1000];

    @Setup
    public void setup() {
        for (var i = 0; i < numbers.length; i++) {
            numbers[i] = i * 7;
            sameNumbers[numbers.length - 1 - i] = i * 7;
            integers[i] = i;
            longs[i] = (long) i;
        }
        for (var i = 0; i < manyTexts.length; i++) {
            manyTexts[i] = "code-" + i;
        }
        for (var i = 0; i < removed.length; i++) {
            removed[i] = "code-" + i * 20;
        }
        for (var i = 0; i < texts.length; i++) {
            texts[i] = "code-" + i;
            otherTexts[i] = "code-" + (i + 250);
        }
    }

    @Benchmark
    public boolean containsNumbers() {
        return ArrayTool.containsAll(numbers, sameNumbers);
    }

    @Benchmark
    public boolean containsTexts() {
        return ArrayTool.containsAll(texts, texts);
    }

    @Benchmark
    public String[] intersectionOfTexts() {
        return ArrayTool.intersection(texts, otherTexts);
    }

    private final String[] manyTexts = new String[1000];
    private final String[] removed = new String[50];
    private final IntRange[] ranges = {new IntRange(1, 5), new IntRange(10, 20), new IntRange(40, 50)};

    @Benchmark
    public String[] removeElements() {
        return org.openl.rules.util.Arrays.removeElement(manyTexts, removed);
    }

    @Benchmark
    public boolean containsInRanges() {
        return RulesUtils.contains(ranges, age);
    }

    private Integer age = 45;

    @Benchmark
    public Integer sumOfIntegers() {
        return Sum.sum(integers);
    }

    @Benchmark
    public Long sumOfLongs() {
        return Sum.sum(longs);
    }
}
