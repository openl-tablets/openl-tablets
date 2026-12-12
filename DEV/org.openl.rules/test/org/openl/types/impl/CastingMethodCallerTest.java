package org.openl.types.impl;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import org.openl.binding.impl.cast.IOpenCast;
import org.openl.types.IOpenMethod;
import org.openl.vm.SimpleRuntimeEnv;

/**
 * A method caller converts the arguments before the call: into a copy of them, or into the array a caller gives away.
 *
 * @author Yury Molchan
 */
class CastingMethodCallerTest {

    private final AtomicReference<Object[]> received = new AtomicReference<>();
    private final CastingMethodCaller caller = new CastingMethodCaller(method(), new IOpenCast[]{toLong(), null});

    @Test
    void convertsTheArgumentsIntoACopyLeavingThoseOfTheCallerAsTheyAre() {
        Object[] args = {1, "text"};

        assertEquals("called", caller.invoke(null, args, new SimpleRuntimeEnv()));

        assertArrayEquals(new Object[]{1, "text"}, args);
        assertNotSame(args, received.get());
        assertArrayEquals(new Object[]{1L, "text"}, received.get());
    }

    @Test
    void convertsTheArgumentsGivenAwayInTheirOwnArray() {
        Object[] args = {1, "text"};

        assertEquals("called", caller.invokeWithOwnArguments(null, args, new SimpleRuntimeEnv()));

        assertSame(args, received.get());
        assertArrayEquals(new Object[]{1L, "text"}, args);
    }

    @Test
    void keepsOnlyTheConversionsOfTheArgumentsNotConvertedYet() {
        var twoCasts = new CastingMethodCaller(caller.getMethod(), new IOpenCast[]{toLong(), toLong()});
        Object[] args = {1L, 2};

        var left = twoCasts.withConverted(new boolean[]{true, false});

        assertEquals("called", left.invoke(null, args, new SimpleRuntimeEnv()));
        assertArrayEquals(new Object[]{1L, 2L}, received.get());
    }

    @Test
    void callsTheMethodThroughAPlainCallerWhenEveryArgumentIsConverted() {
        Object[] args = {1L, "text"};

        var plain = caller.withConverted(new boolean[]{true, false});

        // The operators call a caller faster than the method itself
        assertSame(MethodCaller.class, plain.getClass());
        assertSame(caller.getMethod(), plain.getMethod());
        assertEquals("called", plain.invoke(null, args, new SimpleRuntimeEnv()));
        assertSame(args, received.get());
    }

    private IOpenMethod method() {
        var method = mock(IOpenMethod.class);
        when(method.invoke(any(), any(), any())).thenAnswer(invocation -> {
            received.set(invocation.getArgument(1));
            return "called";
        });
        return method;
    }

    private static IOpenCast toLong() {
        var cast = mock(IOpenCast.class);
        when(cast.convert(any(), any())).thenAnswer(invocation -> ((Integer) invocation.getArgument(0)).longValue());
        return cast;
    }
}
