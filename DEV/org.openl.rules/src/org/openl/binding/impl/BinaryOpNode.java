package org.openl.binding.impl;

import java.util.Objects;

import org.openl.binding.IBoundNode;
import org.openl.syntax.ISyntaxNode;
import org.openl.types.IMethodCaller;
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

    public BinaryOpNode(ISyntaxNode syntaxNode, IBoundNode left, IBoundNode right, IMethodCaller method) {
        super(syntaxNode, Objects.requireNonNull(method, "method cannot be null"), left, right);
        this.left = left;
        this.right = right;
        useBinaryMethod = method.getMethod().getSignature().getParameterTypes().length == 2;
    }

    @Override
    protected Object evaluateRuntime(IRuntimeEnv env) {
        if (staticCall != null) {
            return staticCall.evaluate(env);
        }
        var leftValue = left.evaluate(env);
        var rightValue = right.evaluate(env);

        if (useBinaryMethod) {
            return invokeWithOwnArguments(null, new Object[]{leftValue, rightValue}, env);
        }
        return invokeWithOwnArguments(leftValue, new Object[]{rightValue}, env);
    }
}
