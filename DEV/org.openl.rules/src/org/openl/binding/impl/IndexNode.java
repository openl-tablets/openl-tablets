package org.openl.binding.impl;

import org.jspecify.annotations.Nullable;

import org.openl.binding.BindingDependencies;
import org.openl.binding.IBoundNode;
import org.openl.rules.constants.ConstantOpenField;
import org.openl.syntax.ISyntaxNode;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenIndex;
import org.openl.types.impl.ArrayIndex;
import org.openl.vm.IRuntimeEnv;

/**
 * @author snshor
 */
public class IndexNode extends ATargetBoundNode {

    private final IOpenIndex index;
    private final @Nullable ConstantOpenField dateArray;

    IndexNode(ISyntaxNode syntaxNode, IBoundNode[] children, IBoundNode targetNode, IOpenIndex index) {
        super(syntaxNode, targetNode, children);
        this.index = index;
        this.dateArray = index instanceof ArrayIndex ? ConstantBoundNode.dateArrayOf(targetNode) : null;
    }

    @Override
    public void assign(Object value, IRuntimeEnv env) {
        var target = getTarget(env);

        index.setValue(target, children[0].evaluate(env), value);
    }

    @Override
    protected Object evaluateRuntime(IRuntimeEnv env) {
        if (dateArray != null) {
            return dateArray.getDateElement((Integer) children[0].evaluate(env));
        }
        return index.getValue(getTarget(env), children[0].evaluate(env));
    }

    @Override
    public IOpenClass getType() {
        return index.getElementType();
    }

    @Override
    public boolean isLvalue() {
        return index.isWritable();
    }

    @Override
    public void updateAssignFieldDependency(BindingDependencies dependencies) {
        var target = getTargetNode();
        if (target != null) {
            target.updateAssignFieldDependency(dependencies);
        }
    }

}
