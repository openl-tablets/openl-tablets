package org.openl.rules.lang.xls.binding.wrapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import org.openl.binding.ICastFactory;
import org.openl.binding.impl.cast.IOpenCast;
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

        var cast = mock(IOpenCast.class);
        when(cast.isImplicit()).thenReturn(true);
        when(cast.convert(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var castFactory = mock(ICastFactory.class);
        when(castFactory.getCast(any(), any())).thenReturn(cast);

        var signature = new MethodSignature(new ParameterDeclaration(type, "policy"));
        var injector = new ContextPropertiesInjector(signature,
                castFactory,
                Map.of("lob", JavaOpenClass.STRING));

        var env = new SimpleRuntimeEnv();
        assertTrue(injector.push(new Object[]{new Object()}, env, env));
        assertEquals("Auto", ((IRulesRuntimeContext) env.getContext()).getLob());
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
