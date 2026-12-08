package org.openl.rules.validation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.openl.binding.IBoundNode;
import org.openl.binding.impl.BlockNode;
import org.openl.binding.impl.CastNode;
import org.openl.binding.impl.IfNode;
import org.openl.binding.impl.LoopNode;
import org.openl.message.OpenLMessage;
import org.openl.message.OpenLMessagesUtils;
import org.openl.rules.lang.xls.binding.wrapper.WrapperLogic;
import org.openl.rules.method.table.TableMethod;
import org.openl.rules.types.OpenMethodDispatcher;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;
import org.openl.validation.IOpenLValidator;
import org.openl.validation.ValidationResult;

/**
 * @author Vladyslav Pikus
 */
public final class MethodUnreachableStatementValidator implements IOpenLValidator {

    private static final class Holder {
        private static final MethodUnreachableStatementValidator INSTANCE = new MethodUnreachableStatementValidator();
    }

    public static MethodUnreachableStatementValidator getInstance() {
        return Holder.INSTANCE;
    }

    private MethodUnreachableStatementValidator() {
    }

    @Override
    public ValidationResult validate(IOpenClass openClass) {
        var messages = new ArrayList<OpenLMessage>();
        visit(openClass.getMethods(), messages);
        return ValidationUtils.withMessages(messages);
    }

    private void visit(Collection<IOpenMethod> methods, List<OpenLMessage> messages) {
        for (IOpenMethod method : methods) {
            if (method instanceof OpenMethodDispatcher dispatcher) {
                visit(dispatcher.getCandidates(), messages);
            } else {
                visit(WrapperLogic.unwrapOpenMethod(method), messages);
            }
        }
    }

    private void visit(IOpenMethod method, List<OpenLMessage> messages) {
        if (!(method instanceof TableMethod)) {
            return;
        }
        var boundNode = ((TableMethod) method).getCompositeMethod().getMethodBodyBoundNode();
        visitStatement(boundNode, messages);
    }

    private void visitStatement(IBoundNode blockNode, List<OpenLMessage> messages) {
        switch (blockNode) {
            case LoopNode loop -> visitStatement(loop.getBlockCodeNode(), messages);
            case IfNode ifNode -> {
                visitStatement(ifNode.getThenNode(), messages);
                visitStatement(ifNode.getElseNode(), messages);
            }
            case CastNode cast -> visitStatement(cast.getChildren()[0], messages);
            case BlockNode block -> visitBlock(block.getChildren(), messages);
            case null, default -> {
                // Other statements hold no statements to check
            }
        }
    }

    private void visitBlock(IBoundNode[] children, List<OpenLMessage> messages) {
        for (var i = 0; i < children.length; i++) {
            if (i + 1 < children.length) {
                checkPair(children[i], children[i + 1], messages);
            }
            visitStatement(children[i], messages);
        }
    }

    private void checkPair(IBoundNode prevNode, IBoundNode node, List<OpenLMessage> messages) {
        if (!BoundNodeAnalyzingUtils.nodeMayCompleteNormally(prevNode)) {
            messages.add(OpenLMessagesUtils.newWarnMessage("Unreachable statement", node.getSyntaxNode()));
        }
    }

}
