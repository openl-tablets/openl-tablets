package org.openl.binding.impl;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.binding.exception.AmbiguousMethodException;
import org.openl.types.java.JavaOpenMethod;

/**
 * Checks how a call is bound once the values of its constants are built.
 *
 * @author Yury Molchan
 */
class MethodNodeBinderTest {

    /**
     * A constant built into a value can match several methods where the constant itself matched one. The call then
     * keeps that one method, as the same call with a variable does.
     */
    @Test
    void keepsTheMethodOfTheWrittenValuesWhenTheBuiltOnesMatchSeveral() throws NoSuchMethodException {
        var method = new JavaOpenMethod(Object.class.getMethod("hashCode"));

        assertSame(method, MethodNodeBinder.callerOfBuilt(() -> method));
        assertNull(MethodNodeBinder.callerOfBuilt(() -> null));
        assertNull(MethodNodeBinder.callerOfBuilt(() -> {
            throw new AmbiguousMethodException("read", List.of(method, method));
        }));
    }
}
