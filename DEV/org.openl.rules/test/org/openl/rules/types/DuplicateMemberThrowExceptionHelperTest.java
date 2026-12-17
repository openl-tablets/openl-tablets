package org.openl.rules.types;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import org.openl.binding.exception.DuplicatedMethodException;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;

/**
 * @author Yury Molchan
 */
class DuplicateMemberThrowExceptionHelperTest {

    @Test
    void typesOfOneJavaTypeAndTwoNamesAreNamedBoth() {
        var error = assertThrows(DuplicatedMethodException.class,
                () -> DuplicateMemberThrowExceptionHelper.throwDuplicateMethodExceptionIfMethodsAreNotTheSame(
                        method(type("MyString")), method(type("String"))));

        assertEquals("Method 'calc(MyString p)' cannot be told apart from method 'calc(String p)' with the same"
                + " version, active status, properties set: parameter 'p' is 'MyString' in one and 'String' in the"
                + " other, both the Java type 'java.lang.String'.", error.getMessage());
    }

    @Test
    void twoTypesOfOneNameAreOneTypeToTheReader() {
        var error = assertThrows(DuplicatedMethodException.class,
                () -> DuplicateMemberThrowExceptionHelper.throwDuplicateMethodExceptionIfMethodsAreNotTheSame(
                        method(type("Person")), method(type("Person"))));

        assertEquals("Method 'calc(Person p)' is already used with the same version, active status, properties set.",
                error.getMessage());
    }

    private static IOpenClass type(String name) {
        var type = mock(IOpenClass.class);
        when(type.getDisplayName(anyInt())).thenReturn(name);
        when(type.getName()).thenReturn(name);
        when(type.getInstanceClass()).thenAnswer(invocation -> String.class);
        return type;
    }

    private static IOpenMethod method(IOpenClass parameterType) {
        var signature = mock(IMethodSignature.class);
        when(signature.getNumberOfParameters()).thenReturn(1);
        when(signature.getParameterType(0)).thenReturn(parameterType);
        when(signature.getParameterName(0)).thenReturn("p");
        when(signature.getParameterTypes()).thenReturn(new IOpenClass[]{parameterType});
        var method = mock(IOpenMethod.class);
        when(method.getName()).thenReturn("calc");
        when(method.getSignature()).thenReturn(signature);
        when(method.getType()).thenReturn(parameterType);
        return method;
    }
}
