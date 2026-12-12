package org.openl.binding.impl;

import lombok.RequiredArgsConstructor;

import org.openl.binding.IBindingContext;
import org.openl.binding.IBoundNode;
import org.openl.syntax.ISyntaxNode;
import org.openl.types.IMethodCaller;
import org.openl.types.IOpenClass;

/**
 * Binds the logical {@code and} and {@code or} operators.
 */
@RequiredArgsConstructor
public class BinaryOperatorLogicalNodeBinder extends BinaryOperatorNodeBinder {

    /** {@code true} for the {@code and} operator, {@code false} for {@code or}. */
    private final boolean and;

    @Override
    public IBoundNode bind(ISyntaxNode node, IBindingContext bindingContext) throws Exception {

        if (node.getNumberOfChildren() != 2) {
            return makeErrorNode("Binary node must have 2 subnodes", node, bindingContext);
        }

        IBoundNode[] children = bindChildren(node, bindingContext);
        var left = children[0];
        var right = children[1];

        var leftType = left.getType();
        var rightType = right.getType();

        if ((leftType.getInstanceClass() == boolean.class || leftType.getInstanceClass() == Boolean.class) && (rightType
                .getInstanceClass() == boolean.class || rightType.getInstanceClass() == Boolean.class)) {

            return ConstantFolding.compute(
                    and ? new BinaryOpNodeAnd(node, left, right) : new BinaryOpNodeOr(node, left, right),
                    bindingContext);
        }

        var index = node.getType().lastIndexOf('.');
        var methodName = node.getType().substring(index + 1);
        IMethodCaller methodCaller = findBinaryOperatorMethodCaller(methodName,
                new IOpenClass[]{leftType, rightType},
                bindingContext);

        if (methodCaller == null) {
            String message = errorMsg(methodName, leftType, rightType);
            return makeErrorNode(message, node, bindingContext);
        }

        return ConstantFolding.fold(new BinaryOpNode(node, left, right, methodCaller), bindingContext);
    }

}
