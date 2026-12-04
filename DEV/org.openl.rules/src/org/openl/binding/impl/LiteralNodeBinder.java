/*
 * Created on May 29, 2003 Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.binding.impl;

import org.openl.binding.IBindingContext;
import org.openl.binding.IBoundNode;
import org.openl.syntax.ISyntaxNode;
import org.openl.types.NullOpenClass;
import org.openl.types.java.JavaOpenClass;

/**
 * @author snshor
 */
public class LiteralNodeBinder extends ANodeBinder {

    @Override
    public IBoundNode bind(ISyntaxNode node, IBindingContext bindingContext) {

        var s = node.getText();
        return switch (s) {
            case "null" -> new LiteralBoundNode(node, null, NullOpenClass.the);
            case "true" -> new LiteralBoundNode(node, Boolean.TRUE, JavaOpenClass.BOOLEAN);
            case "false" -> new LiteralBoundNode(node, Boolean.FALSE, JavaOpenClass.BOOLEAN);
            case "(", ")", "[", "]" -> new LiteralBoundNode(node, s.charAt(0), JavaOpenClass.CHAR);
            default -> makeErrorNode("Literal <" + s + "> cannot be resolved", node, bindingContext);
        };
    }

}
