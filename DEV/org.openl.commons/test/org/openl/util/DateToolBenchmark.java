package org.openl.util;

import java.util.Date;
import java.util.concurrent.TimeUnit;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/**
 * Reads the year, the month, the day and the week of a date and makes the dates of a quarter, as rules do with
 * the dates of a request.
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
public class DateToolBenchmark {

    private final Date date = new Date(1_765_500_000_000L);

    private int quarter = 2026 * 4 + 3;

    @Benchmark
    public int weekOfYear() {
        return DateTool.weekOfYear(date);
    }

    @Benchmark
    public int lastDayOfMonth() {
        return DateTool.lastDayOfMonth(date);
    }

    @Benchmark
    public Date lastDateOfQuarter() {
        return DateTool.lastDateOfQuarter(quarter);
    }

    @Benchmark
    public Date firstDateOfQuarter() {
        return DateTool.firstDateOfQuarter(quarter);
    }

    @Benchmark
    public int yearMonthDay() {
        return DateTool.year(date) + DateTool.month(date) + DateTool.dayOfMonth(date);
    }
}
