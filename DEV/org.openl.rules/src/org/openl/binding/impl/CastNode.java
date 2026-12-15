package org.openl.binding.impl;

import java.util.Objects;

import lombok.Getter;

import org.openl.binding.IBoundNode;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.syntax.ISyntaxNode;
import org.openl.types.IOpenClass;
import org.openl.vm.IRuntimeEnv;

/**
 * @author snshor
 */
public class CastNode extends ABoundNode {

    @Getter
    private final IOpenCast cast;
    private final IOpenClass castedType;

    public CastNode(ISyntaxNode castSyntaxNode, IBoundNode bnode, IOpenCast cast, IOpenClass castedType) {
        super(castSyntaxNode == null ? Objects.requireNonNull(bnode, "bnode cannot be null").getSyntaxNode()
                : castSyntaxNode, bnode);
        this.cast = cast;
        this.castedType = castedType;
    }

    @Override
    public void assign(Object value, IRuntimeEnv env) {
        children[0].assign(value, env);
    }

    @Override
    protected Object evaluateRuntime(IRuntimeEnv env) {
        var res = children[0].evaluate(env);
        return cast.convert(res);
    }

    @Override
    public IOpenClass getType() {
        return castedType;
    }

    @Override
    public boolean isLvalue() {
        return children[0].isLvalue();
    }

    @Override
    public int getDims() {
        return children[0].getDims();
    }
}
