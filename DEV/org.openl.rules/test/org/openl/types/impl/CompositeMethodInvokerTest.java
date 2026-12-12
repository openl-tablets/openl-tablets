package org.openl.types.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.openl.OpenL;
import org.openl.binding.IBoundNode;
import org.openl.binding.impl.BlockNode;
import org.openl.binding.impl.ReturnNode;
import org.openl.engine.OpenLManager;
import org.openl.source.impl.StringSourceCodeModule;

/**
 * A {@code return} that ends the body of a method gives its value without leaving the body by an exception.
 *
 * @author Yury Molchan
 */
class CompositeMethodInvokerTest {

    private static final Object[] ARGUMENTS = {3.0, 4.0};

    @ParameterizedTest
    @CsvSource(delimiterString = " | ", textBlock = """
            return a + b;                                  | 7.0
            double c = a + b; return c * 2;                | 14.0
            if (a > b) return a; return b;                 | 4.0
            if (a < b) return a; return b;                 | 3.0
            for (int i = 0; i < 9; i++) { if (i > a) return 1.0 * i; } return b; | 4.0
            """)
    void theLastReturnGivesItsValue(String body, double result) {
        var method = compile(body);
        IBoundNode last = CompositeMethodInvoker.withoutLastReturn(method.getMethodBodyBoundNode());
        while (last instanceof BlockNode) {
            last = last.getChildren()[last.getChildren().length - 1];
        }

        assertFalse(last instanceof ReturnNode, body);
        assertEquals(result, method.invoke(null, ARGUMENTS, OpenL.getInstance().getVm().getRuntimeEnv()), body);
    }

    @ParameterizedTest
    @CsvSource(delimiterString = " | ", textBlock = """
            a + b                                          | 7.0
            if (a > b) { return a; } else { return b; }    | 4.0
            """)
    void aBodyThatEndsWithoutAReturnStaysAsWritten(String body, double result) {
        var method = compile(body);

        assertSame(method.getMethodBodyBoundNode(),
                CompositeMethodInvoker.withoutLastReturn(method.getMethodBodyBoundNode()));
        assertEquals(result, method.invoke(null, ARGUMENTS, OpenL.getInstance().getVm().getRuntimeEnv()), body);
    }

    private static CompositeMethod compile(String body) {
        var openl = OpenL.getInstance();
        var bindingContext = openl.getBinder().makeBindingContext();
        var header = OpenLManager
                .makeMethodHeader(openl, new StringSourceCodeModule("double main(double a, double b)", null), bindingContext);
        var method = OpenLManager.makeMethod(openl, new StringSourceCodeModule(body, null), header, bindingContext);
        assertEquals(0, bindingContext.getErrors().length, () -> body + ": " + bindingContext.getMessages());
        return method;
    }
}
