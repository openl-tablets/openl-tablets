package org.openl.studio.projects.model.trace;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.rules.vm.SimpleRulesVM;
import org.openl.studio.config.ObjectSchemaGeneratorConfiguration;
import org.openl.studio.projects.model.ParameterValue;
import org.openl.studio.projects.service.trace.DebugCommand;
import org.openl.studio.projects.service.trace.DebugListener;
import org.openl.studio.projects.service.trace.TraceDebugger;
import org.openl.studio.projects.service.trace.TraceParameterRegistry;
import org.openl.types.IOpenClass;

/**
 * A step formula that reads a field off a parameter — {@code CountCensus(policy.census)} — must present the
 * field access {@code policy.census} as the input, with the field's own value and type, not the whole
 * {@code policy} parameter it was only reached through.
 *
 * <p>When two parameters share the field's datatype the reader cannot tell which one the formula read, so it
 * lists the referenced parameter whole rather than guessing — and mislabelling — the first.
 *
 * <p>Fixture {@code fieldAccessProject.xlsx}: datatype {@code Policy{census}}, {@code Caller(Policy policy)}
 * whose {@code Count} step calls {@code CountCensus(policy.census)}, and {@code TwoPolicies(Policy prior,
 * Policy current)} whose {@code Pick} step calls {@code CountCensus(current.census)}.
 */
class FieldAccessInputTest {

    private static final String SRC = "test/rules/trace-debug/fieldAccessProject.xlsx";

    @Test
    @DisplayName("The root frame's parameters carry the keys of the traced case, a called table's do not")
    void theRootFrameParametersCarryTheKeysOfTheTracedCase() {
        var compiled = new RulesEngineFactory<>(SRC).getCompiledOpenClass();
        var module = compiled.getOpenClass();
        var policyType = module.findType("Policy");
        var caller = module.getMethod("Caller", new IOpenClass[]{ policyType });
        var classLoader = compiled.getClassLoader();

        var debugger = new TraceDebugger(DebugListener.NOOP);
        debugger.setBreakpoints(Set.of("CountCensus"));
        debugger.start("case-keys", classLoader, false, () -> {
            var env = new SimpleRulesVM().getRuntimeEnv();
            env.setTracer(debugger.tracer());
            var policy = policyType.newInstance(env);
            policyType.getField("census").set(policy, 5, env);
            caller.invoke(module.newInstance(env), new Object[]{ policy }, env);
        });
        try {
            assertEquals(DebugStatus.SUSPENDED, debugger.awaitInitialHalt(20_000));
            var stack = debugger.stack();
            var objectMapper = new ObjectMapper();
            // The case names the policy by the key of the data table row it took it from.
            var mapper = new TraceDebugMapper(objectMapper,
                    new ObjectSchemaGeneratorConfiguration().schemaGenerator(objectMapper),
                    new TraceParameterRegistry(),
                    Map.of("policy", "P-5"));

            var root = mapper.freezeVariables(stack.get(0), classLoader, false).parameters();
            var callee = mapper.freezeVariables(stack.get(1), classLoader, false).parameters();

            assertEquals("policy", root.getFirst().name());
            assertEquals("Policy", root.getFirst().type(), "a value not read yet is named by its type, as the case list names it");
            assertEquals("P-5", root.getFirst().key(), "the case's key stands for the policy the table was given");
            assertEquals("census", callee.getFirst().name());
            assertNull(callee.getFirst().key(), "a value the rules computed is referred to by no key");
        } finally {
            debugger.terminate(20_000);
        }
    }

    @Test
    @DisplayName("A field read off a parameter lists the dotted field, not the whole parameter")
    void parameterFieldAccessIsTheDottedInput() {
        var compiled = new RulesEngineFactory<>(SRC).getCompiledOpenClass();
        var module = compiled.getOpenClass();
        var policyType = module.findType("Policy");
        var caller = module.getMethod("Caller", new IOpenClass[]{ policyType });
        var classLoader = compiled.getClassLoader();

        var debugger = new TraceDebugger(DebugListener.NOOP);
        debugger.setBreakpoints(Set.of("Caller"));
        debugger.start("field-access", classLoader, false, () -> {
            var env = new SimpleRulesVM().getRuntimeEnv();
            env.setTracer(debugger.tracer());
            var policy = policyType.newInstance(env);
            policyType.getField("census").set(policy, 5, env);
            caller.invoke(module.newInstance(env), new Object[]{ policy }, env);
        });
        assertEquals(DebugStatus.SUSPENDED, debugger.awaitInitialHalt(20_000));
        // Run the frame to its own exit so its Count step has executed and its inputs can be read back.
        assertEquals(DebugStatus.SUSPENDED, debugger.command(DebugCommand.STEP_OUT, 20_000));
        var stack = debugger.stack();
        var frame = stack.getLast();
        assertEquals("Caller", frame.getName());

        var objectMapper = new ObjectMapper();
        var mapper = new TraceDebugMapper(objectMapper,
                new ObjectSchemaGeneratorConfiguration().schemaGenerator(objectMapper), new TraceParameterRegistry());
        // Count = CountCensus(policy.census): the input is the census field with its own value, not policy.
        List<ParameterValue> inputs = mapper.freezeStepInputs(frame, "R0C0", classLoader, false).inputs();
        debugger.terminate(20_000);

        assertEquals(List.of("policy.census"), inputs.stream().map(ParameterValue::name).toList(),
                "the field access is the precise input, not the root parameter");
        assertEquals("Integer", inputs.getFirst().description());
        assertNotNull(inputs.getFirst().value(), "the field's recorded value is shown");
        assertEquals(5, inputs.getFirst().value().asInt());
    }

    @Test
    @DisplayName("With two parameters of the field's type, the whole referenced parameter is listed")
    void ambiguousParameterTypeListsTheWholeParameter() {
        var compiled = new RulesEngineFactory<>(SRC).getCompiledOpenClass();
        var module = compiled.getOpenClass();
        var policyType = module.findType("Policy");
        var caller = module.getMethod("TwoPolicies", new IOpenClass[]{ policyType, policyType });
        var classLoader = compiled.getClassLoader();

        var debugger = new TraceDebugger(DebugListener.NOOP);
        debugger.setBreakpoints(Set.of("TwoPolicies"));
        debugger.start("ambiguous", classLoader, false, () -> {
            var env = new SimpleRulesVM().getRuntimeEnv();
            env.setTracer(debugger.tracer());
            var prior = policyType.newInstance(env);
            policyType.getField("census").set(prior, 3, env);
            var current = policyType.newInstance(env);
            policyType.getField("census").set(current, 7, env);
            caller.invoke(module.newInstance(env), new Object[]{ prior, current }, env);
        });
        assertEquals(DebugStatus.SUSPENDED, debugger.awaitInitialHalt(20_000));
        // Run the frame to its own exit so its Pick step has executed and its inputs can be read back.
        assertEquals(DebugStatus.SUSPENDED, debugger.command(DebugCommand.STEP_OUT, 20_000));
        var stack = debugger.stack();
        var frame = stack.getLast();
        assertEquals("TwoPolicies", frame.getName());

        var objectMapper = new ObjectMapper();
        var mapper = new TraceDebugMapper(objectMapper,
                new ObjectSchemaGeneratorConfiguration().schemaGenerator(objectMapper), new TraceParameterRegistry());
        // Pick = CountCensus(current.census): both parameters are of type Policy, so census cannot be pinned
        // to one of them — the referenced parameter `current` is listed whole, never a mislabelled `prior.census`.
        List<ParameterValue> inputs = mapper.freezeStepInputs(frame, "R0C0", classLoader, false).inputs();
        debugger.terminate(20_000);

        assertEquals(List.of("current"), inputs.stream().map(ParameterValue::name).toList(),
                "an ambiguous field access falls back to the whole referenced parameter");
    }
}
