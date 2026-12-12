package org.openl.rules.util;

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

import org.openl.rules.util.dates.DateInterval;

/**
 * Reads and writes dates as text, as rules do with the dates of a request.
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
public class DatesBenchmark {

    private final Date date = new Date(1_765_500_000_000L);

    private final DatePattern readPattern = DatePattern.of("yyyy-MM-dd HH:mm");
    private final DatePattern writePattern = DatePattern.of("yyyy-MM-dd");

    /** A pattern written in the rules is parsed once, when they compile. */
    @Benchmark
    public Date readDateByCompiledPattern() {
        return Dates.toDate("2026-12-12 10:15", readPattern);
    }

    @Benchmark
    public String writeDateByCompiledPattern() {
        return Dates.toString(date, writePattern);
    }

    @Benchmark
    public String writeUsDate() {
        return Dates.toString(date);
    }

    @Benchmark
    public Date readIsoDate() {
        return Dates.toDate("2026-12-12");
    }

    @Benchmark
    public Date readUsDate() {
        return Dates.toDate("12/12/2026");
    }

    @Benchmark
    public Date readDateByPattern() {
        return Dates.toDate("2026-12-12 10:15", DatePattern.of("yyyy-MM-dd HH:mm"));
    }

    @Benchmark
    public String writeDateByPattern() {
        return Dates.toString(date, DatePattern.of("yyyy-MM-dd"));
    }

    private final Date policyStart = new Date(1_735_700_000_000L);

    private int year = 2026;

    @Benchmark
    public Date dateOfFields() {
        return Dates.Date(year, 12, 12);
    }

    @Benchmark
    public Date dateWithItsDaySet() {
        return Dates.setDate(date, year, 3, 15);
    }

    @Benchmark
    public Date dateWithItsTimeSet() {
        return Dates.setTime(date, 10, 15);
    }

    @Benchmark
    public Boolean isLeap() {
        return Dates.isLeap(date);
    }

    @Benchmark
    public Date dateOfFieldsByCalendar() {
        return Dates.calendarDate(year, 12, 12, 0, 0, 0, 0);
    }

    @Benchmark
    public Double yearsBetweenDates() {
        return DateInterval.between(policyStart, date).toYears(DateInterval.Scale.INT);
    }

    @Benchmark
    public Double daysBetweenDates() {
        return DateInterval.between(policyStart, date).toDays();
    }
}
