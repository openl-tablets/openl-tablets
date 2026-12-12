package org.openl.rules.ruleservice.core;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;

import org.junit.jupiter.api.Test;

import org.openl.rules.ruleservice.core.annotations.ExternalParam;
import org.openl.runtime.ASMProxyFactory;
import org.openl.runtime.IOpenLMethodHandler;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMember;
import org.openl.types.IOpenMethod;
import org.openl.types.impl.MethodSignature;
import org.openl.types.impl.ParameterDeclaration;
import org.openl.types.java.JavaOpenClass;

/**
 * Builds the service class of the rules for a service class.
 *
 * @author Yury Molchan
 */
class RuleServiceInstantiationFactoryHelperTest {

    public interface Rules {
        String foo(Object[] values, Object other);
    }

    public interface Service {
        String foo(@ExternalParam String note, Object[] values, Object other);
    }

    @Test
    void matchesParametersAfterExternalParamWithTheRuleParameters() {
        var openMethod = mock(IOpenMethod.class);
        when(openMethod.getSignature()).thenReturn(new MethodSignature(
                new ParameterDeclaration(JavaOpenClass.getOpenClass(Object[].class), "values"),
                new ParameterDeclaration(JavaOpenClass.OBJECT, "other")));
        when(openMethod.getType()).thenReturn(JavaOpenClass.STRING);
        var rules = ASMProxyFactory.newProxyInstance(getClass().getClassLoader(), new Handler(openMethod), Rules.class);

        var serviceClass = RuleServiceInstantiationFactoryHelper
                .buildInterfaceForService(mock(IOpenClass.class), Service.class, getClass().getClassLoader(), rules, false);

        assertSame(Service.class, serviceClass);
    }

    private record Handler(IOpenMember openMember) implements IOpenLMethodHandler<Method, Method> {
        @Override
        public Object invoke(Method method, Object[] args) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Object getTarget() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Method getTargetMember(Method key) {
            throw new UnsupportedOperationException();
        }

        @Override
        public IOpenMember getOpenMember(Method key) {
            return openMember;
        }
    }
}
