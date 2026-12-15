package org.openl.binding.impl;

import java.util.Objects;

import lombok.Getter;

import org.openl.binding.IBoundNode;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.syntax.ISyntaxNode;
import org.openl.types.IOpenClass;
import org.openl.types.java.JavaOpenClass;
import org.openl.vm.IRuntimeEnv;

/**
 * @author snshor
 */
public class ArrayInitializerNode extends ABoundNode {

    @Getter
    private final IOpenClass type;
    private final IOpenCast[] casts;

    public ArrayInitializerNode(ISyntaxNode syntaxNode, IBoundNode[] children, IOpenClass type, IOpenCast[] casts) {
        super(syntaxNode, children);
        this.type = type;
        this.casts = casts;
    }

    /**
     * Whether every element is written as a constant, an array of constants included, so the array has the same
     * content on every run.
     */
    public boolean isConstant() {
        for (var child : children) {
            var constant = child instanceof ArrayInitializerNode array ? array.isConstant()
                    : ConstantBoundNode.isConstant(child);
            if (!constant) {
                return false;
            }
        }
        return true;
    }

    @Override
    protected Object evaluateRuntime(IRuntimeEnv env) {
        var info = type.getAggregateInfo();

        var componentType = Objects.requireNonNull(info.getComponentType(type),
                () -> "Type '%s' is not an array".formatted(type));
        var ary = info.makeIndexedAggregate(componentType, children.length);

        var index = info.getIndex(type, JavaOpenClass.INT);

        for (var i = 0; i < children.length; i++) {
            var obj = children[i].evaluate(env);
            if (casts[i] != null) {
                obj = casts[i].convert(obj);
            }
            index.setValue(ary, i, obj);
        }

        return ary;
    }
}
