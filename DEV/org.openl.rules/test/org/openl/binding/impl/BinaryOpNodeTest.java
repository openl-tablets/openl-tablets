package org.openl.binding.impl;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.junit.jupiter.api.Test;

import org.openl.binding.IBoundNode;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.exception.OpenLRuntimeException;
import org.openl.types.IMethodCaller;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;
import org.openl.types.impl.CastingMethodCaller;
import org.openl.types.impl.MethodCaller;
import org.openl.types.java.JavaOpenClass;
import org.openl.types.java.JavaOpenMethod;
import org.openl.vm.SimpleRuntimeEnv;

/**
 * An operator calls its method with the values of its operands, converted when the method needs other types.
 *
 * @author Yury Molchan
 */
class BinaryOpNodeTest {

    private final List<Object> targets = new ArrayList<>();
    private final List<Object[]> arguments = new ArrayList<>();

    @Test
    void passesBothOperandsToAStaticOperatorConvertingThem() {
        var method = method(2);
        var node = new BinaryOpNode(null, operand(1), operand(2), new CastingMethodCaller(method,
                new IOpenCast[]{toLong(), toLong()}));

        assertEquals("result", node.evaluate(new SimpleRuntimeEnv()));

        assertNull(targets.getFirst());
        assertArrayEquals(new Object[]{1L, 2L}, arguments.getFirst());
    }

    @Test
    void callsTheOperatorOfTheLeftOperandWithTheRightOneConverted() {
        var method = method(1);
        var node = new BinaryOpNode(null, operand(1), operand(2), new CastingMethodCaller(method,
                new IOpenCast[]{toLong()}));

        assertEquals("result", node.evaluate(new SimpleRuntimeEnv()));

        assertEquals(1, targets.getFirst());
        assertArrayEquals(new Object[]{2L}, arguments.getFirst());
    }

    @Test
    void callsAMethodThatConvertsNothingWithTheOperands() {
        var method = method(2);
        IMethodCaller caller = method;
        var node = new BinaryOpNode(null, operand("a"), operand("b"), caller);

        assertEquals("result", node.evaluate(new SimpleRuntimeEnv()));

        assertArrayEquals(new Object[]{"a", "b"}, arguments.getFirst());
        assertSame(method, node.getMethodCaller());
    }

    /** A static Java method takes the operands without an array of them: the same values, result and failures. */
    @Test
    void callsAJavaOperatorWithItsTwoOperands() throws Exception {
        var method = new JavaOpenMethod(Operator.class.getMethod("join", long.class, Object.class));
        var env = new SimpleRuntimeEnv();
        var plain = new MethodCaller(method);

        // More calls than it takes for the method to be called without reflection
        for (var i = 0; i < 40; i++) {
            assertEquals("5+b", new BinaryOpNode(null, operand(5L), operand("b"), method).evaluate(env));
            assertEquals("5+null", new BinaryOpNode(null, operand(5L), operand(null), plain).evaluate(env));
            assertEquals("5+7",
                    new BinaryOpNode(null, operand(5), operand(7), new CastingMethodCaller(method,
                            new IOpenCast[]{toLong(), toLong()})).evaluate(env));
            assertEquals("5+7",
                    new BinaryOpNode(null, operand(5), operand(7), new CastingMethodCaller(method,
                            new IOpenCast[]{toLong(), null})).evaluate(env));

            var absent = new BinaryOpNode(null, operand(null), operand("b"), plain);
            var expected = assertThrows(OpenLRuntimeException.class,
                    () -> plain.invoke(null, new Object[]{null, "b"}, env));
            var e = assertThrows(OpenLRuntimeException.class, () -> absent.evaluate(env));
            assertEquals(expected.getMessage(), e.getMessage());
        }
    }

    /** Public, as the classes with the operators are. */
    @NoArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class Operator {
        public static String join(long left, Object right) {
            return left + "+" + right;
        }
    }

    private IOpenMethod method(int parameters) {
        var signature = mock(IMethodSignature.class);
        when(signature.getParameterTypes()).thenReturn(new IOpenClass[parameters]);
        var method = mock(IOpenMethod.class);
        when(method.getMethod()).thenReturn(method);
        when(method.getSignature()).thenReturn(signature);
        when(method.getType()).thenReturn(JavaOpenClass.OBJECT);
        when(method.invoke(any(), any(), any())).thenAnswer(invocation -> {
            targets.add(invocation.getArgument(0));
            arguments.add(invocation.getArgument(1));
            return "result";
        });
        return method;
    }

    private static IBoundNode operand(Object value) {
        var node = mock(IBoundNode.class);
        when(node.evaluate(any())).thenReturn(value);
        return node;
    }

    private static IOpenCast toLong() {
        var cast = mock(IOpenCast.class);
        when(cast.convert(any(), any())).thenAnswer(invocation -> ((Integer) invocation.getArgument(0)).longValue());
        return cast;
    }
}
