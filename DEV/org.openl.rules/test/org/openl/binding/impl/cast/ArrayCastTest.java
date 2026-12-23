package org.openl.binding.impl.cast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import org.openl.types.NullOpenClass;
import org.openl.types.java.JavaOpenClass;

/**
 * The cast of an array gives a new array of the target type, whether its elements are copied in one move or converted
 * one by one.
 *
 * @author Yury Molchan
 */
class ArrayCastTest {

    private final CastFactory factory = new CastFactory();

    ArrayCastTest() {
        factory.setMethodFactory(NullOpenClass.the);
    }

    private Object cast(Object array, Class<?> from, Class<?> to) {
        var cast = factory.getCast(JavaOpenClass.getOpenClass(from), JavaOpenClass.getOpenClass(to));
        assertInstanceOf(ArrayCast.class, cast);
        return cast.convert(array);
    }

    @Test
    void copiesAnArrayOfTheTargetTypeDeclaredWider() {
        Object[] texts = new String[]{"a", null, "b"};

        var result = cast(texts, Object[].class, String[].class);

        assertEquals(String[].class, result.getClass());
        assertArrayEquals(texts, (String[]) result);
        assertNotSame(texts, result);
    }

    @Test
    void convertsTheElementsOfAWiderArrayOneByOne() {
        var result = cast(new Object[]{"a", null, "b"}, Object[].class, String[].class);

        assertEquals(String[].class, result.getClass());
        assertArrayEquals(new String[]{"a", null, "b"}, (String[]) result);
    }

    @Test
    void rejectsAnElementOfAnotherType() {
        assertThrows(ClassCastException.class, () -> cast(new Object[]{"a", 1}, Object[].class, String[].class));
    }

    @Test
    void boxesTheElementsOfPrimitives() {
        assertArrayEquals(new Integer[]{1, 2}, (Integer[]) cast(new int[]{1, 2}, int[].class, Integer[].class));
    }

    @Test
    void castsNestedArrays() {
        Object[][] texts = new String[][]{{"a"}, null, {}};

        var result = cast(texts, Object[][].class, String[][].class);

        assertEquals(String[][].class, result.getClass());
        assertArrayEquals(texts, (String[][]) result);
    }

    @Test
    void keepsAMissingArray() {
        assertNull(cast(null, Object[].class, String[].class));
    }

    @Test
    void rejectsAValueThatIsNoArray() {
        var e = assertThrows(ClassCastException.class, () -> cast("text", Object[].class, String[].class));
        assertEquals("Cannot cast 'java.lang.String' to 'java.lang.String'.", e.getMessage());
    }
}
