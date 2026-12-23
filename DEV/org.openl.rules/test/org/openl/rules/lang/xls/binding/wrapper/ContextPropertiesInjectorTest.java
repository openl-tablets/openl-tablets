package org.openl.rules.lang.xls.binding.wrapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import org.openl.binding.ICastFactory;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.rules.annotations.ContextProperty;
import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.impl.MethodSignature;
import org.openl.types.impl.ParameterDeclaration;
import org.openl.types.java.JavaOpenClass;
import org.openl.vm.SimpleRuntimeEnv;

/**
 * A field of an argument puts its value into the runtime context of the call.
 *
 * @author Yury Molchan
 */
class ContextPropertiesInjectorTest {

    @Test
    void aFieldOfAPropertyTheContextLacksLeavesTheOtherFieldsInjected() {
        var type = mock(IOpenClass.class);
        when(type.getName()).thenReturn("Policy");
        var unknown = contextField(type, "region", "unknownProperty", "North");
        var lob = contextField(type, "lineOfBusiness", "lob", "Auto");
        when(type.getFields()).thenReturn(List.of(unknown, lob));

        var castFactory = castOfAnything();

        var signature = new MethodSignature(new ParameterDeclaration(type, "policy"));
        var injector = new ContextPropertiesInjector(signature,
                castFactory,
                Map.of("lob", JavaOpenClass.STRING));

        var env = new SimpleRuntimeEnv();
        assertTrue(injector.push(new Object[]{new Object()}, env, env));
        assertEquals("Auto", ((IRulesRuntimeContext) env.getContext()).getLob());
    }

    @Test
    void aValueTheContextAlreadyHasKeepsTheCallInTheCurrentContext() {
        var env = new SimpleRuntimeEnv();
        var context = (IRulesRuntimeContext) env.getContext();
        context.setLob("Auto");
        var injector = lobInjector("Auto");

        assertFalse(injector.push(new Object[]{new Object()}, env, env));
        assertSame(context, env.getContext());
    }

    @Test
    void aValueThatDiffersRunsTheCallInACopyOfTheContext() {
        var env = new SimpleRuntimeEnv();
        var context = (IRulesRuntimeContext) env.getContext();
        context.setLob("Home");
        var injector = lobInjector("Auto");

        assertTrue(injector.push(new Object[]{new Object()}, env, env));
        assertEquals("Auto", ((IRulesRuntimeContext) env.getContext()).getLob());
        assertEquals("Home", context.getLob());
        injector.pop(env);
        assertSame(context, env.getContext());
    }

    @Test
    void aPropertyOfAJavaBeanMarkedAsAContextOneIsInjected() {
        var injector = new ContextPropertiesInjector(
                new MethodSignature(new ParameterDeclaration(JavaOpenClass.getOpenClass(Policy.class), "policy"),
                        new ParameterDeclaration(JavaOpenClass.DOUBLE, "rate")),
                castOfAnything(),
                Map.of("lob", JavaOpenClass.STRING));

        var env = new SimpleRuntimeEnv();
        assertTrue(injector.push(new Object[]{new Policy(), 1.5}, env, env));
        assertEquals("Auto", ((IRulesRuntimeContext) env.getContext()).getLob());
    }

    @Test
    void theClassesOfTheJdkPutNothingIntoTheContext() {
        var injector = new ContextPropertiesInjector(
                new MethodSignature(new ParameterDeclaration(JavaOpenClass.DOUBLE, "rate"),
                        new ParameterDeclaration(JavaOpenClass.STRING, "name"),
                        new ParameterDeclaration(JavaOpenClass.getOpenClass(Map[].class), "values")),
                castOfAnything(),
                Map.of("lob", JavaOpenClass.STRING));

        var env = new SimpleRuntimeEnv();
        var context = env.getContext();
        assertFalse(injector.push(new Object[]{1.5, "name", new Map[0]}, env, env));
        assertSame(context, env.getContext());
    }

    /** A Java bean of a project: its line of business is a property of the context. */
    public static class Policy {
        @ContextProperty("lob")
        public String getLineOfBusiness() {
            return "Auto";
        }

        public String getName() {
            return "P-1";
        }
    }

    private static ICastFactory castOfAnything() {
        var cast = mock(IOpenCast.class);
        when(cast.isImplicit()).thenReturn(true);
        when(cast.convert(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var castFactory = mock(ICastFactory.class);
        when(castFactory.getCast(any(), any())).thenReturn(cast);
        return castFactory;
    }

    private static ContextPropertiesInjector lobInjector(String lob) {
        var type = mock(IOpenClass.class);
        when(type.getName()).thenReturn("Policy");
        var field = contextField(type, "lineOfBusiness", "lob", lob);
        when(type.getFields()).thenReturn(List.of(field));
        var castFactory = castOfAnything();
        return new ContextPropertiesInjector(new MethodSignature(new ParameterDeclaration(type, "policy")),
                castFactory,
                Map.of("lob", JavaOpenClass.STRING));
    }

    private static IOpenField contextField(IOpenClass owner, String name, String property, String value) {
        var field = mock(IOpenField.class);
        when(field.getName()).thenReturn(name);
        when(field.getType()).thenReturn(JavaOpenClass.STRING);
        when(field.getDeclaringClass()).thenReturn(owner);
        when(field.isContextProperty()).thenReturn(true);
        when(field.getContextProperty()).thenReturn(property);
        when(field.get(any(), any())).thenReturn(value);
        return field;
    }
}
