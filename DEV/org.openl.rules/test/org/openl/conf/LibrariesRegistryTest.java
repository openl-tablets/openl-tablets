package org.openl.conf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import org.openl.binding.exception.AmbiguousMethodException;
import org.openl.rules.annotations.Operator;
import org.openl.types.IOpenClass;
import org.openl.types.java.JavaOpenClass;

/**
 * The methods of the libraries found by the exact types of their parameters, as a cast between two types is.
 *
 * @author Yury Molchan
 */
class LibrariesRegistryTest {

    private static final IOpenClass INT = JavaOpenClass.INT;
    private static final IOpenClass LONG = JavaOpenClass.LONG;
    private static final IOpenClass STRING = JavaOpenClass.STRING;

    @Test
    void findsAnOperatorByTheTypesOfItsParameters() {
        var methods = new LibrariesRegistry().asMethodFactory();

        var cast = methods.getMethod("autocast", new IOpenClass[]{INT, LONG});

        assertEquals(LONG, cast.getType());
        assertEquals(INT, cast.getSignature().getParameterType(0));
        assertSame(cast, methods.getMethod("autocast", new IOpenClass[]{INT, LONG}));
        assertNull(methods.getMethod("autocast", new IOpenClass[]{STRING, LONG}));
        assertNull(methods.getMethod("autocast", new IOpenClass[]{INT}));
        assertNull(methods.getMethod("noSuchOperator", new IOpenClass[]{INT, LONG}));
    }

    @Test
    void findsAnOperatorOfALibraryOfTheModuleInPlaceOfTheDefaultOne() {
        var registry = new LibrariesRegistry();
        registry.addJavalib(OwnCasts.class);
        var methods = registry.asMethodFactory();

        assertEquals(OwnCasts.class,
                methods.getMethod("autocast", new IOpenClass[]{INT, LONG}).getDeclaringClass().getInstanceClass());
        assertEquals(STRING, methods.getMethod("autocast", new IOpenClass[]{STRING, STRING}).getType());
    }

    @Test
    void failsOnAnOperatorTwoLibrariesDeclareAlike() {
        var registry = new LibrariesRegistry();
        registry.addJavalib(OwnCasts.class);
        registry.addJavalib(OtherCasts.class);
        var methods = registry.asMethodFactory();
        var types = new IOpenClass[]{STRING, STRING};

        assertThrows(AmbiguousMethodException.class, () -> methods.getMethod("autocast", types));
    }

    public static final class OwnCasts {

        private OwnCasts() {
        }

        @Operator
        public static long autocast(int x, long y) {
            return x;
        }

        @Operator
        public static String autocast(String x, String y) {
            return x;
        }
    }

    public static final class OtherCasts {

        private OtherCasts() {
        }

        @Operator
        public static String autocast(String x, String y) {
            return y;
        }
    }
}
