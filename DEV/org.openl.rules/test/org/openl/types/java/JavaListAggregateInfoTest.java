package org.openl.types.java;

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
 * Checks that an element of a list is read as an element of an array: an index out of the list gives no element.
 *
 * @author Yury Molchan
 */
class JavaListAggregateInfoTest {

    static Stream<Arguments> readsElement() {
        return Stream.of(arguments("l[0]", 3),
                arguments("l[1]", 5),
                arguments("l[2]", null),
                arguments("l[-1]", null),
                arguments("Integer i = null; l[i]", null),
                arguments("Integer[] a = {3, 5}; a[-1]", null));
    }

    @ParameterizedTest
    @MethodSource
    void readsElement(String expression, Object expected) {
        var code = "List l = new ArrayList(); l.add(3); l.add(5); " + expression;
        assertEquals(expected, OpenLManager.run(OpenL.getInstance(), new StringSourceCodeModule(code, null)));
    }
}
