package org.openl.types.java;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import org.openl.exception.OpenLRuntimeException;

/**
 * @author Yury Molchan
 */
class JavaOpenMethodTest {

    private static final OpenLRuntimeException OWN = new OpenLRuntimeException("own");

    @Test
    void aStaticMethodOfTwoParametersIsCalledWithItsTwoArguments() throws Exception {
        var concat = method("concat", String.class, String.class);

        assertTrue(concat.isStaticOfTwo());
        assertTrue(concat.isStaticOfOneOrTwo());
        assertFalse(method("one", String.class).isStaticOfTwo());
        assertTrue(method("one", String.class).isStaticOfOneOrTwo());
        assertFalse(method("instance", String.class, String.class).isStaticOfTwo());
        assertFalse(method("instance", String.class, String.class).isStaticOfOneOrTwo());
        // a hot method is called directly, and gives the same
        for (var i = 0; i < MethodInvoker.HOT_CALLS * 2; i++) {
            assertEquals("ab", concat.invokeStatic("a", "b"));
        }
        assertEquals("ab", concat.invoke(null, new Object[]{"a", "b"}, null));
    }

    @Test
    void aFailureOfACallWithTwoArgumentsIsReportedAsOfACallWithAnArray() throws Exception {
        var fail = method("fail", String.class, String.class);

        var e = assertThrows(OpenLRuntimeException.class, () -> fail.invokeStatic("Bo", "om"));
        var byArray = assertThrows(OpenLRuntimeException.class,
                () -> fail.invoke(null, new Object[]{"Bo", "om"}, null));
        assertEquals(byArray.getMessage(), e.getMessage());
        assertTrue(e.getMessage().startsWith("Failure in the method '"), e.getMessage());
        assertTrue(e.getMessage().endsWith("Cause: Boom"), e.getMessage());
        assertInstanceOf(IllegalStateException.class, e.getCause());

        // arguments the method cannot take
        var rejected = assertThrows(OpenLRuntimeException.class, () -> fail.invokeStatic(1, 2));
        assertInstanceOf(IllegalArgumentException.class, rejected.getCause());

        // an error of the rules comes as it is
        assertSame(OWN, assertThrows(OpenLRuntimeException.class, () -> method("own", String.class, String.class)
                .invokeStatic("a", "b")));
    }

    private static JavaOpenMethod method(String name, Class<?>... parameterTypes) throws Exception {
        return new JavaOpenMethod(Fixture.class.getMethod(name, parameterTypes));
    }

    public static class Fixture {
        public static String concat(String first, String second) {
            return first + second;
        }

        public static String one(String value) {
            return value;
        }

        public String instance(String first, String second) {
            return first + second;
        }

        public static String fail(String first, String second) {
            throw new IllegalStateException(first + second);
        }

        public static String own(String first, String second) {
            throw OWN;
        }
    }
}
