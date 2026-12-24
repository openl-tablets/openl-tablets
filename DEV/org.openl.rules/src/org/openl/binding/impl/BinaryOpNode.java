package org.openl.binding.impl;

import org.jspecify.annotations.Nullable;

import org.openl.binding.IBoundNode;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.syntax.ISyntaxNode;
import org.openl.types.IMethodCaller;
import org.openl.types.impl.CastingMethodCaller;
import org.openl.types.impl.MethodCaller;
import org.openl.types.java.JavaOpenMethod;
import org.openl.vm.IRuntimeEnv;

/**
 * @author snshor
 */
public class BinaryOpNode extends MethodBoundNode {
    public static Object evaluateBinaryMethod(IRuntimeEnv env, Object[] pars, IMethodCaller boundMethod) {

        if (boundMethod.getMethod().getSignature().getParameterTypes().length == 2) {
            return boundMethod.invoke(null, pars, env);
        }

        return boundMethod.invoke(pars[0], new Object[]{pars[1]}, env);
    }

    private final boolean useBinaryMethod;
    private final IBoundNode left;
    private final IBoundNode right;
    /** The operator when it is a Java method that takes the two operands without an array of them. */
    private final @Nullable JavaOpenMethod pair;
    private final @Nullable IOpenCast leftCast;
    private final @Nullable IOpenCast rightCast;

    public BinaryOpNode(ISyntaxNode syntaxNode, IBoundNode left, IBoundNode right, IMethodCaller method) {
        super(syntaxNode, method, left, right);
        this.left = left;
        this.right = right;
        useBinaryMethod = method.getMethod().getSignature().getParameterTypes().length == 2;
        var casting = method.getClass() == CastingMethodCaller.class ? (CastingMethodCaller) method : null;
        var plain = casting != null || method.getClass() == MethodCaller.class || method instanceof JavaOpenMethod;
        pair = plain && method.getMethod() instanceof JavaOpenMethod java && java.isStaticOfTwo() ? java : null;
        leftCast = casting != null && pair != null ? casting.getCast(0) : null;
        rightCast = casting != null && pair != null ? casting.getCast(1) : null;
    }

    @Override
    protected Object evaluateRuntime(IRuntimeEnv env) {
        var leftValue = left.evaluate(env);
        var rightValue = right.evaluate(env);

        if (pair != null) {
            return pair.invokeStatic(leftCast == null ? leftValue : leftCast.convert(leftValue, env),
                    rightCast == null ? rightValue : rightCast.convert(rightValue, env));
        }
        if (useBinaryMethod) {
            return invokeWithOwnArguments(null, new Object[]{leftValue, rightValue}, env);
        }
        return invokeWithOwnArguments(leftValue, new Object[]{rightValue}, env);
    }
}
