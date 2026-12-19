package org.openl.binding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;

import org.junit.jupiter.api.Test;

/**
 * The method a call by name with arguments of some types reaches.
 *
 * @author Yury Molchan
 */
class MethodUtilTest {

    // The parameters only tell the overloads apart
    @SuppressWarnings("java:S1172")
    public static class Service {
        public String calculate(Object value) {
            return "object";
        }

        public String calculate(String value) {
            return "string";
        }

        public int count(int value) {
            return value;
        }
    }

    @Test
    void findsTheMethodNeedingTheFewestConversions() {
        assertEquals(String.class, find("calculate", String.class).getParameterTypes()[0]);
        assertEquals(Object.class, find("calculate", Integer.class).getParameterTypes()[0]);
        assertEquals(int.class, find("count", Integer.class).getParameterTypes()[0]);
    }

    @Test
    void findsNothingForArgumentsNoMethodTakes() {
        assertNull(find("count", String.class));
        assertNull(find("calculate", String.class, String.class));
        assertNull(find("unknown"));
    }

    @Test
    void takesAnArgumentOfAnUnknownType() {
        assertEquals("calculate", find("calculate", (Class<?>) null).getName());
    }

    @Test
    void looksThroughTheMethodsOnceForTheSameCall() {
        var types = new Class<?>[]{String.class};
        var first = find("calculate", types);
        // The types of the call are copied, so a caller changing them later does not change the call kept
        types[0] = Integer.class;

        assertSame(first, find("calculate", String.class));
        assertEquals(Object.class, find("calculate", types).getParameterTypes()[0]);
    }

    @Test
    void keepsOnlyTheCallsOfArgumentsLivingAsLongAsTheClass() throws Exception {
        var location = MethodUtilTest.class.getProtectionDomain().getCodeSource().getLocation();
        try (var loader = new URLClassLoader(new URL[]{location}, null)) {
            // The same class loaded once more, as a service redeployed apart from this one would load it
            var foreign = loader.loadClass(Service.class.getName());

            assertTrue(MethodUtil.outlive(new Class<?>[]{String.class, null, Service.class}, Service.class));
            assertFalse(MethodUtil.outlive(new Class<?>[]{foreign}, Service.class));
            assertFalse(MethodUtil.outlive(new Class<?>[]{Service.class}, String.class));
            // A call that is not kept still finds its method
            assertEquals(Object.class, find("calculate", foreign).getParameterTypes()[0]);
        }
    }

    private static Method find(String name, Class<?>... types) {
        return MethodUtil.getMatchingAccessibleMethod(Service.class, name, types);
    }
}
