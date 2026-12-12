package org.openl.rules.calc.element;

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
import org.openjdk.jmh.infra.Blackhole;

import org.openl.types.IOpenClass;
import org.openl.types.impl.ComponentTypeArrayOpenClass;
import org.openl.types.java.JavaOpenClass;
import org.openl.types.java.JavaOpenMethod;
import org.openl.vm.IRuntimeEnv;
import org.openl.vm.SimpleRuntimeEnv;

/**
 * Calculates the formula cells of a spreadsheet, whose results are of several types.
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
public class SpreadsheetCellBenchmark {

    private final SpreadsheetCell[] cells = new SpreadsheetCell[64];
    private final Object[] params = new Object[0];
    private final IRuntimeEnv env = new SimpleRuntimeEnv();

    public SpreadsheetCellBenchmark() {
        IOpenClass[] types = {JavaOpenClass.getOpenClass(Double.class), JavaOpenClass.STRING,
            ComponentTypeArrayOpenClass.createComponentTypeArrayOpenClass(JavaOpenClass.STRING, 1),
            JavaOpenClass.getOpenClass(java.math.BigDecimal.class)};
        try {
            var formula = new JavaOpenMethod(SpreadsheetCellBenchmark.class.getMethod("formula"));
            for (var i = 0; i < cells.length; i++) {
                cells[i] = new SpreadsheetCell(i / 8, i % 8, null, SpreadsheetCellType.METHOD);
                cells[i].setType(types[i % types.length]);
                cells[i].setValue(formula);
            }
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    public static Object formula() {
        return "result";
    }

    @Benchmark
    public void calculateFormulaCells(Blackhole blackhole) {
        for (var cell : cells) {
            blackhole.consume(cell.invoke(null, params, env));
        }
    }
}
