package org.openl.rules.runtime;

import java.lang.reflect.Array;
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

import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.vm.IRuntimeEnv;
import org.openl.vm.SimpleRuntimeEnv;

/**
 * Checks a policy of 1,000 drivers and 1,000 vehicles before a rule runs, in a project without vocabularies.
 *
 * <p>{@code knownTypes} is the check a service makes: the module knows that no type of the policy holds a
 * vocabulary. {@code everyObject} looks into each object, as a check without the module does.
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
public class ArgumentValidationBenchmark {

    private static final int OBJECTS = 1000;

    private XlsModuleOpenClass module;
    private IMethodSignature signature;
    private Object[] arguments;
    private final IRuntimeEnv env = new SimpleRuntimeEnv();

    @Setup
    public void setup() throws ReflectiveOperationException {
        var factory = new RulesEngineFactory<>("test/rules/validation/Plain");
        factory.setExecutionMode(true);
        module = (XlsModuleOpenClass) factory.getCompiledOpenClass().getOpenClass();
        signature = module.getMethods()
                .stream()
                .filter(method -> "firstPoints".equals(method.getName()))
                .findFirst()
                .orElseThrow()
                .getSignature();

        var policy = module.findType("Policy").getInstanceClass().getConstructor().newInstance();
        set(policy, "setDrivers", arrayOf(module.findType("Driver")));
        set(policy, "setVehicles", arrayOf(module.findType("Vehicle")));
        arguments = new Object[]{policy};
    }

    private static Object arrayOf(IOpenClass type) throws ReflectiveOperationException {
        var array = Array.newInstance(type.getInstanceClass(), OBJECTS);
        for (var i = 0; i < OBJECTS; i++) {
            Array.set(array, i, type.getInstanceClass().getConstructor().newInstance());
        }
        return array;
    }

    private static void set(Object bean, String setter, Object value) throws ReflectiveOperationException {
        bean.getClass().getMethod(setter, value.getClass()).invoke(bean, value);
    }

    @Benchmark
    public void knownTypes() {
        ValidationHandler.validateArguments(signature, module, env, arguments);
    }

    @Benchmark
    public void everyObject() {
        ValidationHandler.validateArguments(signature, null, env, arguments);
    }
}
