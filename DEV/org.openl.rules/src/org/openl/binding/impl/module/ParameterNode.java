package org.openl.binding.impl.module;

import lombok.Getter;

import org.openl.binding.impl.ABoundNode;
import org.openl.syntax.ISyntaxNode;
import org.openl.types.IOpenClass;
import org.openl.vm.IRuntimeEnv;

/**
 * @author snshor
 */
@Getter
public class ParameterNode extends ABoundNode {

    protected final String name;
    protected final IOpenClass type;
    protected final String contextProperty;

    ParameterNode(ISyntaxNode syntaxNode, String name, IOpenClass type) {
        this(syntaxNode, name, type, null);
    }

    ParameterNode(ISyntaxNode syntaxNode, String name, IOpenClass type, String contextProperty) {
        super(syntaxNode);
        this.name = name;
        this.type = type;
        this.contextProperty = contextProperty;
    }

    @Override
    protected Object evaluateRuntime(IRuntimeEnv env) {
        throw new UnsupportedOperationException();
    }
}
