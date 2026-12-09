package org.openl.rules.ruleservice.core.interceptors;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

import java.lang.reflect.Method;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

import org.openl.rules.ruleservice.core.annotations.ExternalParam;
import org.openl.rules.ruleservice.core.interceptors.annotations.ServiceCallAfterInterceptor;
import org.openl.types.IOpenClass;

class DynamicInterfaceAnnotationEnhancerHelperTest {

    public interface Service {
        String foo(Integer policy);
    }

    public interface Template {
        @ServiceCallAfterInterceptor(Converter.class)
        String foo(@ExternalParam String note, @RulesType("java.lang.Integer") Object policy);
    }

    public static class Converter extends AbstractServiceMethodAfterReturningAdvice<String> {
        @Override
        public String afterReturning(Method interfaceMethod, Object result, Object... args) {
            return String.valueOf(result);
        }
    }

    @Test
    void templateWithExternalParamBeforeRulesTypeIsApplied() throws Exception {
        var decorated = DynamicInterfaceAnnotationEnhancerHelper
                .decorate(Service.class, Template.class, mock(IOpenClass.class), getClass().getClassLoader());

        var foo = Arrays.stream(decorated.getMethods()).filter(m -> m.getName().equals("foo")).findFirst().orElseThrow();
        assertArrayEquals(new Class<?>[]{String.class, Integer.class}, foo.getParameterTypes());
        assertEquals(Converter.class, foo.getAnnotation(ServiceCallAfterInterceptor.class).value()[0]);
    }
}
