package org.openl.binding.impl;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.binding.IBoundNode;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.types.IMethodCaller;
import org.openl.types.impl.CastingMethodCaller;
import org.openl.types.impl.MethodCaller;
import org.openl.types.java.JavaOpenMethod;
import org.openl.vm.IRuntimeEnv;

/**
 * A call of a static Java method of one or two parameters, which takes the arguments without an array of them.
 *
 * <p>The arguments are converted, and the result and the failures are the same, as when the method is called through
 * its {@link IMethodCaller}.
 *
 * @author Yury Molchan
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class StaticCall {

    private final JavaOpenMethod method;
    private final IBoundNode first;
    private final @Nullable IOpenCast firstCast;
    /** Absent for a method of one parameter. */
    private final @Nullable IBoundNode second;
    private final @Nullable IOpenCast secondCast;

    /** The call of the method with the given arguments, or {@code null} when it needs an array of them. */
    static @Nullable StaticCall of(@Nullable IMethodCaller caller, IBoundNode @Nullable [] arguments) {
        // A plain assignment has no method to call
        if (caller == null || arguments == null || !(caller.getMethod() instanceof JavaOpenMethod method)
                || !method.isStaticOfOneOrTwo() || method.getNumberOfParameters() != arguments.length) {
            return null;
        }
        var casting = caller.getClass() == CastingMethodCaller.class ? (CastingMethodCaller) caller : null;
        if (casting == null && caller.getClass() != MethodCaller.class && caller != method) {
            // Another caller may do more than call the method
            return null;
        }
        var two = arguments.length == 2;
        return new StaticCall(method,
                arguments[0],
                casting == null ? null : casting.getCast(0),
                two ? arguments[1] : null,
                casting == null || !two ? null : casting.getCast(1));
    }

    @Nullable Object evaluate(IRuntimeEnv env) {
        var a = first.evaluate(env);
        var b = second == null ? null : second.evaluate(env);
        return method.invokeStatic(firstCast == null ? a : firstCast.convert(a, env),
                secondCast == null ? b : secondCast.convert(b, env));
    }
}
