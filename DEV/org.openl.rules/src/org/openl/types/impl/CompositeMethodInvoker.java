package org.openl.types.impl;


import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.binding.IBoundMethodNode;
import org.openl.binding.IBoundNode;
import org.openl.binding.impl.ABoundNode;
import org.openl.binding.impl.BlockNode;
import org.openl.binding.impl.ControlSignalReturn;
import org.openl.types.Invokable;
import org.openl.vm.IRuntimeEnv;

/**
 * Invoker for {@link CompositeMethod}.
 *
 * @author DLiauchuk
 */
@Slf4j
public class CompositeMethodInvoker implements Invokable {

    // Final, so that a thread which gets the invoker through a data race sees what it runs.
    private final @Nullable IBoundMethodNode methodBodyBoundNode;

    private final @Nullable IBoundNode expressionNode;

    public CompositeMethodInvoker(IBoundMethodNode methodBodyBoundNode, CompositeMethod method) {
        this.expressionNode = singleExpression(methodBodyBoundNode, method);
        this.methodBodyBoundNode = expressionNode == null ? methodBodyBoundNode : null;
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
            log.debug("Error occurred: ", csret);
            return csret.getReturnValue();
        } finally {
            env.popThis();
        }
    }

}
