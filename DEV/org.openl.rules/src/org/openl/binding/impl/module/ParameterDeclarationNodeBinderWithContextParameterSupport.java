package org.openl.binding.impl.module;

import org.openl.binding.IBindingContext;
import org.openl.binding.IBoundNode;
import org.openl.binding.impl.ANodeBinder;
import org.openl.binding.impl.BindHelper;
import org.openl.syntax.ISyntaxNode;
import org.openl.syntax.impl.IdentifierNode;
import org.openl.types.IOpenClass;
import org.openl.util.TableNameChecker;

/**
 * Binds a parameter of a method header. A parameter may be bound to a property of the runtime context, as in
 * {@code String state context.usState}.
 *
 * @author Marat Kamalov
 */
public class ParameterDeclarationNodeBinderWithContextParameterSupport extends ANodeBinder {

    @Override
    public IBoundNode bind(ISyntaxNode node, IBindingContext bindingContext) throws Exception {
        IBoundNode typeNode = bindChildNode(node.getChild(0), bindingContext);
        var type = typeNode.getType();
        var name = node.getChild(1).getText();
        if (node.getNumberOfChildren() > 2) {
            validateMetaData(node.getChild(2), bindingContext);
        }
        if (TableNameChecker.isInvalidJavaIdentifier(name)) {
            return makeErrorNode("Illegal parameter declaration.", node, bindingContext);
        }
        return makeParameterNode(node, name, type, bindingContext);
    }

    private static void validateMetaData(ISyntaxNode syntaxNode, IBindingContext bindingContext) {
        if (syntaxNode.getNumberOfChildren() == 2) {
            var identifierNode = (IdentifierNode) syntaxNode.getChild(0);
            if (!"context".equals(identifierNode.getText())) {
                BindHelper
                        .processError("Illegal context parameter declaration.", syntaxNode.getChild(0), bindingContext);
            }
        } else {
            BindHelper.processError("Illegal context parameter declaration.", syntaxNode, bindingContext);
        }
    }

    private static IBoundNode makeParameterNode(ISyntaxNode node,
                                                String name,
                                                IOpenClass type,
                                                IBindingContext bindingContext) {
        if (node.getNumberOfChildren() > 2) {
            var syntaxNode = node.getChild(2);
            if (syntaxNode.getNumberOfChildren() == 2) {
                var contextPropertyIdentifierNode = (IdentifierNode) syntaxNode.getChild(1);
                var contextProperty = contextPropertyIdentifierNode.getText();
                String errorMessage = ContextPropertyBinderUtils
                        .validateContextProperty(contextProperty, type, bindingContext);
                if (errorMessage != null) {
                    contextProperty = null;
                    BindHelper.processError(errorMessage, contextPropertyIdentifierNode, bindingContext);
                }
                return new ParameterNode(node, name, type, contextProperty);
            }
        }
        return new ParameterNode(node, name, type);
    }
}
