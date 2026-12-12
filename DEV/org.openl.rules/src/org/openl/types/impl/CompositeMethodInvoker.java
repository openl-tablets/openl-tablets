package org.openl.types.impl;


import org.jspecify.annotations.Nullable;

import org.openl.binding.IBoundMethodNode;
import org.openl.binding.IBoundNode;
import org.openl.binding.impl.ABoundNode;
import org.openl.binding.impl.BlockNode;
import org.openl.binding.impl.ControlSignalReturn;
import org.openl.binding.impl.ReturnNode;
import org.openl.types.Invokable;
import org.openl.vm.IRuntimeEnv;

/**
 * Invoker for {@link CompositeMethod}.
 *
 * @author DLiauchuk
 */
public class CompositeMethodInvoker implements Invokable {

    // Final, so that a thread which gets the invoker through a data race sees what it runs.
    private final @Nullable IBoundMethodNode methodBodyBoundNode;

    private final @Nullable IBoundNode expressionNode;

    public CompositeMethodInvoker(IBoundMethodNode methodBodyBoundNode, CompositeMethod method) {
        var body = withoutLastReturn(methodBodyBoundNode);
        this.expressionNode = singleExpression(body, method);
        this.methodBodyBoundNode = expressionNode == null ? body : null;
    }

    /**
     * The body whose last statement gives its value instead of returning it: a {@code return} that ends a body
     * leaves it by an exception, which costs several times the expression it returns. A body gives the value of
     * its last statement, so the result is the same. Any other {@code return} stays as written.
     */
    static IBoundMethodNode withoutLastReturn(IBoundMethodNode methodBodyBoundNode) {
        return valued(methodBodyBoundNode) instanceof IBoundMethodNode body ? body : methodBodyBoundNode;
    }

    /** The statement that gives the value its last {@code return} returns, or the statement itself. */
    private static IBoundNode valued(IBoundNode statement) {
        if (statement instanceof ReturnNode last && last.getChildren().length == 1) {
            return last.getChildren()[0];
        }
        var statements = statement.getChildren();
        if (statement.getClass() != BlockNode.class || statements == null || statements.length == 0) {
            return statement;
        }
        var lastStatement = statements[statements.length - 1];
        var lastValued = lastStatement == null ? null : valued(lastStatement);
        if (lastValued == lastStatement) {
            return statement;
        }
        var valued = statements.clone();
        valued[valued.length - 1] = lastValued;
        return new BlockNode(statement.getSyntaxNode(), ((BlockNode) statement).getLocalFrameSize(), valued);
    }

    /** The only expression of a body that declares no local variable, or {@code null} for any other body. */
    private static @Nullable IBoundNode singleExpression(IBoundMethodNode methodBodyBoundNode, CompositeMethod method) {
        if (methodBodyBoundNode instanceof BlockNode mbb) {
            var children = mbb.getChildren();
            if (children != null && children.length == 1 && mbb.getLocalFrameSize() == method.getSignature()
                    .getNumberOfParameters()) {
                return children[0];
            }
        }
        return null;
    }

    public void removeDebugInformation() {
        if (expressionNode != null) {
            clearSyntaxNodes(expressionNode);
        }
        if (methodBodyBoundNode != null) {
            clearSyntaxNodes(methodBodyBoundNode);
        }
    }

    private static void clearSyntaxNodes(IBoundNode boundNode) {
        if (boundNode instanceof ABoundNode node) {
            node.setSyntaxNode(null);
        }
        var children = boundNode.getChildren();
        if (children != null) {
            for (IBoundNode child : children) {
                if (child != null) {
                    clearSyntaxNodes(child);
                }
            }
        }
    }

    @Override
    public Object invoke(Object target, Object[] params, IRuntimeEnv env) {
        try {
            env.pushThis(target);
            var runner = env.getRunner();

            return expressionNode == null ? runner.run(methodBodyBoundNode, params, env)
                    : runner.runExpression(expressionNode, params, env);
        } catch (ControlSignalReturn csret) {
            return csret.getReturnValue();
        } finally {
            env.popThis();
        }
    }

}
