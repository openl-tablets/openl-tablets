package org.openl.binding.impl;

import org.openl.binding.IBindingContext;
import org.openl.binding.IBoundNode;
import org.openl.binding.impl.cast.CastFactory;
import org.openl.syntax.ISyntaxNode;
import org.openl.types.IOpenClass;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.ClassUtils;

/**
 * This binder is used for both: if-then-else statement and ternary q-mark statement.
 *
 * @author Yury Molchan
 */
public class IfNodeBinder extends ANodeBinder {

    @Override
    public IBoundNode bind(ISyntaxNode node, IBindingContext bindingContext) throws Exception {
        IBoundNode conditionNode = bindChildNode(node.getChild(0), bindingContext);

        IBoundNode checkConditionNode = BindHelper.checkConditionBoundNode(conditionNode, bindingContext);

        if (checkConditionNode != conditionNode) {
            return checkConditionNode;
        }

        IBoundNode thenNode = bindChildNode(node.getChild(1), bindingContext);
        var type = thenNode.getType();

        if (node.getNumberOfChildren() == 3) {
            // else branch
            IBoundNode elseNode = bindChildNode(node.getChild(2), bindingContext);
            var elseType = elseNode.getType();

            return ConstantFolding.branch(
                    buildIfElseNode(node, bindingContext, conditionNode, thenNode, type, elseNode, elseType),
                    bindingContext);
        }
        return new IfNode(node, conditionNode, thenNode, getWrapperIfPrimitive(type));


    }

    private static IOpenClass getWrapperIfPrimitive(IOpenClass openClass) {
        if (openClass.getInstanceClass() != null && openClass.getInstanceClass().isPrimitive()) {
            return JavaOpenClass.getOpenClass(ClassUtils.primitiveToWrapper(openClass.getInstanceClass()));
        }
        return openClass;
    }

    protected IBoundNode buildIfElseNode(ISyntaxNode node,
                                         IBindingContext bindingContext,
                                         IBoundNode conditionNode,
                                         IBoundNode thenNode,
                                         IOpenClass type,
                                         IBoundNode elseNode,
                                         IOpenClass elseType) {
        CastToWiderType castToWiderType = CastToWiderType.create(bindingContext, type, elseType);

        type = castToWiderType.getWiderType();
        var cast1 = castToWiderType.getCast1();
        if (cast1 != null && cast1.getDistance() != CastFactory.NO_CAST_DISTANCE) {
            thenNode = ConstantFolding.cast(thenNode, cast1, type, bindingContext);
        }
        var cast2 = castToWiderType.getCast2();
        if (cast2 != null && cast2.getDistance() != CastFactory.NO_CAST_DISTANCE) {
            elseNode = ConstantFolding.cast(elseNode, cast2, type, bindingContext);
        }
        return new IfNode(node, conditionNode, thenNode, elseNode, type);
    }
}
