package org.openl.binding.impl;

import org.openl.binding.IBindingContext;
import org.openl.binding.IBoundNode;
import org.openl.rules.calc.CustomSpreadsheetResultOpenClass;
import org.openl.syntax.ISyntaxNode;
import org.openl.types.IOpenClass;

public class IfNodeBinderWithCSRSupport extends IfNodeBinder {

    @Override
    protected IBoundNode buildIfElseNode(ISyntaxNode node,
                                         IBindingContext bindingContext,
                                         IBoundNode conditionNode,
                                         IBoundNode thenNode,
                                         IOpenClass type,
                                         IBoundNode elseNode,
                                         IOpenClass elseType) {
        if (type instanceof CustomSpreadsheetResultOpenClass type1
                && elseType instanceof CustomSpreadsheetResultOpenClass type2
                && !type1.equals(type2) && type1.getModule() == type2.getModule()) {
            return new IfNode(node,
                    conditionNode,
                    thenNode,
                    elseNode,
                    type1.getModule().buildOrGetCombinedSpreadsheetResult(type1, type2));
        }
        return super.buildIfElseNode(node, bindingContext, conditionNode, thenNode, type, elseNode, elseType);
    }

}
