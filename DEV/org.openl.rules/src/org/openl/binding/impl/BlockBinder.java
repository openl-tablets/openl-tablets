/*
 * Created on May 28, 2003 Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.binding.impl;

import org.openl.binding.IBindingContext;
import org.openl.binding.IBoundNode;
import org.openl.syntax.ISyntaxNode;

/**
 * @author snshor
 */
public class BlockBinder extends ANodeBinder {

    @Override
    public IBoundNode bind(ISyntaxNode node, IBindingContext bindingContext) {

        IBoundNode[] children;

        try {
            bindingContext.pushLocalVarContext();
            children = bindChildren(node, bindingContext);
        } finally {
            bindingContext.popLocalVarContext();
        }

        return new BlockNode(node, bindingContext.getLocalVarFrameSize(), children);
    }

}
