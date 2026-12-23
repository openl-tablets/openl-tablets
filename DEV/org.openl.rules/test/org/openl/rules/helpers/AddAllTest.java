package org.openl.rules.helpers;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import org.openl.OpenL;
import org.openl.engine.OpenLManager;
import org.openl.source.impl.StringSourceCodeModule;

/**
 * Checks that add and addAll join arrays and values in their order into an array of the closest common type of the
 * elements, whether the elements are copied as they are or converted one by one.
 *
 * @author Yury Molchan
 */
class AddAllTest {

    static Stream<Arguments> joinedArray() {
        return Stream.of(
                arguments("add(new int[] {1, 2}, 3)", new int[]{1, 2, 3}),
                arguments("add(0, new int[] {1, 2})", new int[]{0, 1, 2}),
                arguments("add(new String[] {\"a\"}, \"b\")", new String[]{"a", "b"}),
                arguments("add(new int[] {1}, (Integer) 2)", new Integer[]{1, 2}),
                arguments("add(new int[] {1}, 2.5)", new double[]{1, 2.5}),
                arguments("addAll(new String[] {\"a\"}, new String[] {\"b\", \"c\"})", new String[]{"a", "b", "c"}),
                arguments("addAll(new int[] {1}, new int[0], new int[] {2, 3})", new int[]{1, 2, 3}),
                arguments("addAll(new int[] {1}, new double[] {2.5})", new double[]{1, 2.5}),
                arguments("addAll(new Integer[] {1, null}, new int[] {2})", new Integer[]{1, null, 2}),
                arguments("addAll(new Integer[] {1}, new Double[] {2.5, null})", new Double[]{1.0, 2.5, null}),
                arguments("addAll(new Integer[] {1}, new Number[] {2L})", new Number[]{1, 2L}),
                arguments("addAll((int[]) null, new int[] {1})", new int[]{1}),
                arguments("addAll(new String[][] {{\"a\"}}, new String[] {\"b\"})",
                        new String[][]{{"a"}, {"b"}}));
    }

    @ParameterizedTest
    @MethodSource
    void joinedArray(String expression, Object expected) {
        var result = OpenLManager.run(OpenL.getInstance(), new StringSourceCodeModule(expression, null));
        assertArrayEquals(new Object[]{expected}, new Object[]{result}, expression);
        assertEquals(expected.getClass(), result.getClass(), expression);
    }
}
