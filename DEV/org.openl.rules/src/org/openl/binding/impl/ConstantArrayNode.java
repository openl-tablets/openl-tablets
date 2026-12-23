package org.openl.binding.impl;

import java.lang.reflect.Array;

import lombok.Getter;

import org.openl.binding.IBoundNode;
import org.openl.types.IOpenClass;
import org.openl.vm.IRuntimeEnv;

/**
 * An array computed when the rules compile, such as the values of a vocabulary that {@code getValues(Region)} gives.
 *
 * <p>No run computes the array again. Every run gets a copy of it, so a rule may change the array it gets. The
 * elements are texts, numbers or booleans, which nothing can change, so the copies share them.
 *
 * <p>The computed expression stays its child for the tools that read the rules, such as the links and the
 * dependencies shown in OpenL Studio. Rules compiled only to be executed do not keep it.
 *
 * @author Yury Molchan
 */
final class ConstantArrayNode extends ABoundNode {

    private final Object array;
    @Getter
    private final IOpenClass type;

    ConstantArrayNode(IBoundNode expression, Object array, boolean keepExpression) {
        super(expression.getSyntaxNode(), keepExpression ? new IBoundNode[]{expression} : IBoundNode.EMPTY);
        this.array = array;
        this.type = expression.getType();
    }

    @Override
    protected Object evaluateRuntime(IRuntimeEnv env) {
        if (array instanceof Object[] objects) {
            return objects.clone();
        }
        var length = Array.getLength(array);
        var copy = Array.newInstance(array.getClass().getComponentType(), length);
        System.arraycopy(array, 0, copy, 0, length);
        return copy;
    }
}
