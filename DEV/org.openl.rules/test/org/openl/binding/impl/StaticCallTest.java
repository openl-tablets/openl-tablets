package org.openl.binding.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.junit.jupiter.api.Test;

import org.openl.binding.IBoundNode;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.exception.OpenLRuntimeException;
import org.openl.types.IMethodCaller;
import org.openl.types.impl.CastingMethodCaller;
import org.openl.types.impl.MethodCaller;
import org.openl.types.java.JavaOpenMethod;
import org.openl.vm.SimpleRuntimeEnv;

/**
 * A function of one or two parameters gets its arguments without an array of them: the same values, result and
 * failures as with one.
 *
 * @author Yury Molchan
 */
class StaticCallTest {

    private final SimpleRuntimeEnv env = new SimpleRuntimeEnv();
    private final List<Object> evaluated = new ArrayList<>();

    @Test
    void callsAFunctionOfOneParameter() throws Exception {
        var method = method("twice", long.class);
        var converting = new CastingMethodCaller(method, new IOpenCast[]{toLong()});

        // More calls than it takes for the method to be called without reflection
        for (var i = 0; i < 40; i++) {
            assertEquals(10L, new MethodBoundNode(null, method, argument(5L)).evaluate(env));
            assertEquals(10L, new MethodBoundNode(null, new MethodCaller(method), argument(5L)).evaluate(env));
            assertEquals(10L, new MethodBoundNode(null, converting, argument(5)).evaluate(env));
        }
    }

    @Test
    void callsAFunctionOfTwoParametersWithTheArgumentsInTheirOrder() throws Exception {
        var method = method("minus", long.class, Object.class);
        var converting = new CastingMethodCaller(method, new IOpenCast[]{toLong(), null});

        for (var i = 0; i < 40; i++) {
            evaluated.clear();
            assertEquals("5-b", new MethodBoundNode(null, new MethodCaller(method), argument(5L), argument("b"))
                    .evaluate(env));
            assertEquals("7-null", new MethodBoundNode(null, converting, argument(7), argument(null)).evaluate(env));
            assertEquals(Arrays.asList(5L, "b", 7, null), evaluated);
        }
    }

    @Test
    void aFailureIsTheSame() throws Exception {
        IMethodCaller caller = new MethodCaller(method("twice", long.class));
        var node = new MethodBoundNode(null, caller, argument(null));

        for (var i = 0; i < 40; i++) {
            var expected = assertThrows(OpenLRuntimeException.class,
                    () -> caller.invoke(null, new Object[]{null}, env));
            var e = assertThrows(OpenLRuntimeException.class, () -> node.evaluate(env));
            assertEquals(expected.getMessage(), e.getMessage());
        }
    }

    @Test
    void otherCallsNeedAnArray() throws Exception {
        var method = method("twice", long.class);
        IBoundNode[] one = {argument(5L)};

        assertNotNull(StaticCall.of(method, one));
        assertNull(StaticCall.of(null, one));
        assertNull(StaticCall.of(method, null));
        assertNull(StaticCall.of(method, new IBoundNode[]{argument(5L), argument(5L)}));
        assertNull(StaticCall.of(method("three", int.class, int.class, int.class),
                new IBoundNode[]{argument(1), argument(2), argument(3)}));
        assertNull(StaticCall.of(method("instance", long.class), one));
        // A caller that may do more than call the method
        assertNull(StaticCall.of(new MethodCaller(method) {
        }, one));
    }

    /** Public, as the classes with the functions are. */
    @NoArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class Functions {
        public static long twice(long value) {
            return 2 * value;
        }

        public static String minus(long first, Object second) {
            return first + "-" + second;
        }

        public static int three(int a, int b, int c) {
            return a + b + c;
        }

        public long instance(long value) {
            return value;
        }
    }

    private static JavaOpenMethod method(String name, Class<?>... parameterTypes) throws Exception {
        return new JavaOpenMethod(Functions.class.getMethod(name, parameterTypes));
    }

    private IBoundNode argument(Object value) {
        var node = mock(IBoundNode.class);
        when(node.evaluate(any())).thenAnswer(invocation -> {
            evaluated.add(value);
            return value;
        });
        return node;
    }

    private static IOpenCast toLong() {
        var cast = mock(IOpenCast.class);
        when(cast.convert(any(), any())).thenAnswer(invocation -> ((Integer) invocation.getArgument(0)).longValue());
        return cast;
    }
}
