package org.openl.rules.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.Test;

import org.openl.types.IMethodSignature;
import org.openl.types.IOpenMethod;
import org.openl.types.java.JavaOpenClass;
import org.openl.vm.SimpleRuntimeEnv;

/**
 * @author Yury Molchan
 */
class OpenLRulesMethodHandlerTest {

    @Test
    void voidMethodOfVoidRuleReturnsNothing() throws Exception {
        assertNull(invokeVoidRule("run"));
    }

    @Test
    void primitiveMethodOfVoidRuleReturnsItsDefault() throws Exception {
        assertEquals(0, invokeVoidRule("count"));
    }

    private static Object invokeVoidRule(String name) throws Exception {
        var rule = mock(IOpenMethod.class);
        when(rule.getType()).thenReturn(JavaOpenClass.CLS_VOID);
        var signature = mock(IMethodSignature.class);
        when(rule.getSignature()).thenReturn(signature);
        var method = Service.class.getMethod(name);
        var handler = new OpenLRulesMethodHandler(new Object(), Map.of(method, rule), SimpleRuntimeEnv::new);
        return handler.invoke(method, new Object[0]);
    }

    interface Service {
        void run();

        int count();
    }
}
