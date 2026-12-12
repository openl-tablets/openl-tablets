package org.openl.rules.validation;

import org.openl.binding.IBoundNode;
import org.openl.binding.impl.BlockNode;
import org.openl.binding.impl.CastNode;
import org.openl.binding.impl.IfNode;
import org.openl.binding.impl.LiteralBoundNode;
import org.openl.binding.impl.LoopNode;
import org.openl.binding.impl.ReturnNode;

/**
 * @author Vladyslav Pikus
 */
final class BoundNodeAnalyzingUtils {

    private BoundNodeAnalyzingUtils() {
    }

    public static boolean nodeMayCompleteNormally(IBoundNode node) {
        return switch (node) {
            case ReturnNode ignored -> false;
            case LoopNode loopNode -> loopNodeMayCompleteNormally(loopNode);
            case IfNode ifNode -> ifNodeMayCompleteNormally(ifNode);
            case CastNode castNode -> nodeMayCompleteNormally(castNode.getChildren()[0]);
            case BlockNode blockNode -> blockNodeMayCompleteNormally(blockNode);
            case null, default -> true;
        };
    }

    private static boolean loopNodeMayCompleteNormally(LoopNode loopNode) {
        var conditionNode = loopNode.getConditionNode();
        if (conditionNode == null) {
            return false;
        }
        final Object value = computeConstantExpression(conditionNode);
        return Boolean.TRUE != value;
    }

    private static boolean ifNodeMayCompleteNormally(IfNode ifNode) {
        if (ifNode.getConditionNode() instanceof LiteralBoundNode literal
                && literal.getValue() instanceof Boolean value) {
            return nodeMayCompleteNormally(value.booleanValue() ? ifNode.getThenNode() : ifNode.getElseNode());
        }
        return nodeMayCompleteNormally(ifNode.getThenNode()) || nodeMayCompleteNormally(ifNode.getElseNode());
    }

    private static boolean blockNodeMayCompleteNormally(BlockNode blockNode) {
        if (blockNode == null) {
            return true;
        }
        var children = blockNode.getChildren();
        for (IBoundNode child : children) {
            if (!nodeMayCompleteNormally(child)) {
                return false;
            }
        }
        return true;
    }

    private static Object computeConstantExpression(IBoundNode conditionNode) {
        if (!(conditionNode instanceof LiteralBoundNode literalNode)) {
            return null;
        }
        return literalNode.getValue();
    }

}
