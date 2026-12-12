package org.openl.types.impl;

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

import org.openl.OpenL;
import org.openl.engine.OpenLManager;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.types.IOpenMethod;
import org.openl.vm.IRuntimeEnv;

/**
 * Adds two numbers in the body of a method: as an expression, and as the {@code return} of it.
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
public class MethodReturnBenchmark {

    private final Object[] arguments = {3.0, 4.0};
    private IRuntimeEnv env;
    private IOpenMethod expression;
    private IOpenMethod lastReturn;
    private IOpenMethod returnInACondition;

    @Setup
    public void setup() {
        var openl = OpenL.getInstance();
        env = openl.getVm().getRuntimeEnv();
        expression = compile(openl, "a + b");
        lastReturn = compile(openl, "return a + b;");
        returnInACondition = compile(openl, "if (a < b) return a + b; return a;");
    }

    private static IOpenMethod compile(OpenL openl, String body) {
        var bindingContext = openl.getBinder().makeBindingContext();
        var header = OpenLManager
                .makeMethodHeader(openl, new StringSourceCodeModule("double main(double a, double b)", null), bindingContext);
        return OpenLManager.makeMethod(openl, new StringSourceCodeModule(body, null), header, bindingContext);
    }

    /** The environment each call of a rule from Java makes. */
    @Benchmark
    public Object environmentOfACall() {
        return new org.openl.rules.vm.SimpleRulesVM().getRuntimeEnv();
    }

    @Benchmark
    public Object expression() {
        return expression.invoke(null, arguments, env);
    }

    @Benchmark
    public Object lastReturn() {
        return lastReturn.invoke(null, arguments, env);
    }

    @Benchmark
    public Object returnInACondition() {
        return returnInACondition.invoke(null, arguments, env);
    }
}
