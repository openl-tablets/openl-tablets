package org.openl.binding.impl.cast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Array;
import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.types.IOpenClass;
import org.openl.types.NullOpenClass;
import org.openl.types.java.JavaOpenClass;

class CastFactoryTest {

    private final CastFactory factory;

    public CastFactoryTest() {
        factory = new CastFactory();
        factory.setMethodFactory(NullOpenClass.the);
    }

    @Test
    void findsTheJavaClassOfAWrappedSuperclass() {
        // A type of its own over Long whose superclass is a type of its own over Number.
        var number = mock(IOpenClass.class);
        doReturn(Number.class).when(number).getInstanceClass();
        var wrapped = mock(IOpenClass.class);
        doReturn(Long.class).when(wrapped).getInstanceClass();
        when(wrapped.superClasses()).thenReturn(List.of(number));

        var integer = JavaOpenClass.getOpenClass(Integer.class);
        assertEquals(JavaOpenClass.getOpenClass(Number.class), factory.findParentClass(integer, wrapped));
    }

    @Test
    void testPrimitives() {
        javaCastTest(Integer.class, int.class);
        javaCastTest(int.class, Integer.class);
        javaCastTest(Boolean.class, boolean.class);
        javaCastTest(boolean.class, Boolean.class);
        javaCastTest(Void.class, void.class);
        javaCastTest(void.class, Void.class);
    }

    @Test
    void typeToOneElementArrayCastTest() {
        javaCastTest(Integer.class, Integer[].class);
        javaCastTest(int.class, int[].class);
        javaCastTest(int.class, Integer[].class);
        javaCastTest(Boolean.class, Object[].class);
        javaCastTest(Integer[].class, Integer[][].class);
        javaDownCastTest(Object.class, Object[].class);
        javaDownCastTest(Object[].class, Object[][].class);
        javaDownCastTest(Object[].class, Integer[][].class);
        javaCastTest(boolean.class, Object[].class);
    }

    @Test
    void arrayTest() {
        javaArrayCastTest(Integer[][].class, int[][].class);
        javaArrayCastTest(int[].class, Integer[].class);
        javaArrayCastTest(Boolean[][][].class, boolean[][][].class);
        javaArrayCastTest(boolean[][][][].class, Boolean[][][][].class);
        javaArrayCastTest(Object.class, Integer[][].class);
        javaArrayCastTest(Object[].class, Integer[][][].class);
        javaArrayCastTest(Integer[][][].class, Object[].class);
        javaArrayCastTest(int[].class, Object[].class);

        Integer[][][][] x = new Integer[5][4][0][1];
        var cast = factory.getCast(JavaOpenClass.getOpenClass(Integer[][][][].class),
                JavaOpenClass.getOpenClass(int[][][][].class));
        assertNotNull(cast);
        var y = (int[][][][]) cast.convert(x);
        for (var i = 0; i < 5; i++) {
            for (var j = 0; j < 4; j++) {
                assertEquals(0, Array.getLength(y[i][j]));
            }
        }
        x = new Integer[5][4][1][1];
        for (var i = 0; i < 5; i++) {
            for (var j = 0; j < 4; j++) {
                for (var k = 0; k < 1; k++) {
                    for (var w = 0; w < 1; w++) {
                        x[i][j][k][w] = 31 + i * 101 ^ j >>> 3 + k * 721 - w * 13;
                    }
                }
            }
        }
        y = (int[][][][]) cast.convert(x);
        for (var i = 0; i < 5; i++) {
            for (var j = 0; j < 4; j++) {
                for (var k = 0; k < 1; k++) {
                    for (var w = 0; w < 1; w++) {
                        assertEquals(x[i][j][k][w].intValue(), y[i][j][k][w]);
                    }
                }
            }
        }

        cast = factory.getCast(JavaOpenClass.getOpenClass(Object.class),
                JavaOpenClass.getOpenClass(Integer[][][][].class));
        assertFalse(cast.isImplicit());
        var z = (Integer[][][][]) cast.convert(x);
        for (var i = 0; i < 5; i++) {
            for (var j = 0; j < 4; j++) {
                for (var k = 0; k < 1; k++) {
                    for (var w = 0; w < 1; w++) {
                        assertEquals(x[i][j][k][w], z[i][j][k][w]);
                    }
                }
            }
        }

        cast = factory.getCast(JavaOpenClass.getOpenClass(Object.class), JavaOpenClass.getOpenClass(int[][][][].class));
        assertFalse(cast.isImplicit());
        y = (int[][][][]) cast.convert(x);
        for (var i = 0; i < 5; i++) {
            for (var j = 0; j < 4; j++) {
                for (var k = 0; k < 1; k++) {
                    for (var w = 0; w < 1; w++) {
                        assertEquals(x[i][j][k][w].intValue(), y[i][j][k][w]);
                    }
                }
            }
        }
        Integer[][][][] from = x;
        var downCast = factory.getCast(JavaOpenClass.getOpenClass(Object.class),
                JavaOpenClass.getOpenClass(int[][][][][].class));
        assertFalse(downCast.isImplicit());
        assertThrows(ClassCastException.class, () -> convertTo4DimIntArray(downCast, from));
        var arrayCast = factory.getCast(JavaOpenClass.getOpenClass(Integer[][][][][].class),
                JavaOpenClass.getOpenClass(int[][][][][].class));
        assertThrows(ClassCastException.class, () -> convertTo4DimIntArray(arrayCast, from));

        assertNull(factory.getCast(JavaOpenClass.getOpenClass(Integer[][][][][].class),
                JavaOpenClass.getOpenClass(int[][][][].class)));
    }

    @Test
    void interfacesDownCastTest() {
        // should allow downcast from Object -> List
        var cast = factory.getCast(JavaOpenClass.getOpenClass(Object.class),
                JavaOpenClass.getOpenClass(List.class));
        assertNotNull(cast);
        assertEquals(JavaDownCast.class, cast.getClass());

        // should allow downcast from Apple -> List
        cast = factory.getCast(JavaOpenClass.getOpenClass(Apple.class), JavaOpenClass.getOpenClass(List.class));
        assertNotNull(cast);
        assertEquals(JavaDownCast.class, cast.getClass());

        // should allow downcast from Number -> Integer when target class is final and implements this interface
        cast = factory.getCast(JavaOpenClass.getOpenClass(Number.class), JavaOpenClass.getOpenClass(Integer.class));
        assertNotNull(cast);
        assertEquals(JavaDownCast.class, cast.getClass());

        // should allow downcast from List -> Apple
        cast = factory.getCast(JavaOpenClass.getOpenClass(List.class), JavaOpenClass.getOpenClass(Apple.class));
        assertNotNull(cast);
        assertEquals(JavaDownCast.class, cast.getClass());

        // should allow downcast from Apple -> Fruit when target class extends source class
        cast = factory.getCast(JavaOpenClass.getOpenClass(Apple.class), JavaOpenClass.getOpenClass(Fruit.class));
        assertNotNull(cast);
        assertEquals(JavaDownCast.class, cast.getClass());

        cast = factory.getCast(JavaOpenClass.getOpenClass(Object[][].class),
                JavaOpenClass.getOpenClass(Apple[][].class));
        assertNotNull(cast);
        assertEquals(ArrayCast.class, cast.getClass());

        cast = factory.getCast(JavaOpenClass.getOpenClass(Object[].class), JavaOpenClass.getOpenClass(Apple[][].class));
        assertNotNull(cast);
        assertEquals(JavaDownCast.class, cast.getClass());
    }

    @Test
    void interfacesUpCastTest() {
        // should allow upcast from List -> Object
        var cast = factory.getCast(JavaOpenClass.getOpenClass(List.class),
                JavaOpenClass.getOpenClass(Object.class));
        assertNotNull(cast);
        assertSame(JavaIdentityCast.UP, cast);

        // should allow upcast from AppleFinalList -> List
        cast = factory.getCast(JavaOpenClass.getOpenClass(Integer.class), JavaOpenClass.getOpenClass(Number.class));
        assertNotNull(cast);
        assertSame(JavaIdentityCast.UP, cast);

        // should allow upcast from Fruit -> Apple
        cast = factory.getCast(JavaOpenClass.getOpenClass(Fruit.class), JavaOpenClass.getOpenClass(Apple.class));
        assertNotNull(cast);
        assertSame(JavaIdentityCast.UP, cast);

        cast = factory.getCast(JavaOpenClass.getOpenClass(Apple[][].class), JavaOpenClass.getOpenClass(Object[].class));
        assertNotNull(cast);
        assertSame(JavaIdentityCast.UP_ARRAY, cast);
    }

    @Test
    void shouldNotAllowCast() {
        // should not allow downcast from Integer -> Apple when source class is final
        var cast = factory.getCast(JavaOpenClass.getOpenClass(Integer.class),
                JavaOpenClass.getOpenClass(Apple.class));
        assertNull(cast);

        // should not allow downcast from List -> Integer when target class is final and does not implement source
        cast = factory.getCast(JavaOpenClass.getOpenClass(List.class), JavaOpenClass.getOpenClass(Integer.class));
        assertNull(cast);

        // should not allow downcast from Integer -> List
        cast = factory.getCast(JavaOpenClass.getOpenClass(Integer.class), JavaOpenClass.getOpenClass(List.class));
        assertNull(cast);

        // should not allow downcast from String[][] -> List when source class is array
        cast = factory.getCast(JavaOpenClass.getOpenClass(String[][].class), JavaOpenClass.getOpenClass(List.class));
        assertNull(cast);

        cast = factory.getCast(JavaOpenClass.getOpenClass(Object[][].class), JavaOpenClass.getOpenClass(List.class));
        assertNull(cast);

        // should not allow downcast from Apple -> Dog
        cast = factory.getCast(JavaOpenClass.getOpenClass(Apple.class), JavaOpenClass.getOpenClass(Dog.class));
        assertNull(cast);

        // should not allow downcast from List -> String[][]
        cast = factory.getCast(JavaOpenClass.getOpenClass(List.class), JavaOpenClass.getOpenClass(String[][].class));
        assertNull(cast);

        cast = factory.getCast(JavaOpenClass.getOpenClass(List.class), JavaOpenClass.getOpenClass(Object[][].class));
        assertNull(cast);

        cast = factory.getCast(JavaOpenClass.getOpenClass(Apple[][].class),
                JavaOpenClass.getOpenClass(Integer[][].class));
        assertNull(cast);
    }

    void javaCastTest(Class<?> from, Class<?> to) {

        var cast = factory.getCast(JavaOpenClass.getOpenClass(from), JavaOpenClass.getOpenClass(to));
        assertNotNull(cast);
        assertTrue(cast.isImplicit());

    }

    void javaDownCastTest(Class<?> from, Class<?> to) {
        var cast = factory.getCast(JavaOpenClass.getOpenClass(from), JavaOpenClass.getOpenClass(to));
        assertNotNull(cast);
        assertInstanceOf(JavaDownCast.class, cast);
    }

    void javaArrayCastTest(Class<?> from, Class<?> to) {

        var cast = factory.getCast(JavaOpenClass.getOpenClass(from), JavaOpenClass.getOpenClass(to));
        assertNotNull(cast);

    }

    private static int[][][][] convertTo4DimIntArray(IOpenCast cast, Object from) {
        return (int[][][][]) cast.convert(from);
    }

    private static class Apple {
    }

    private static class Fruit extends Apple {
    }

    private static class Dog {
    }

}
