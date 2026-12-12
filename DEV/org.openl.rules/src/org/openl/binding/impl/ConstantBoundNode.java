package org.openl.binding.impl;

import lombok.Getter;
import org.jspecify.annotations.Nullable;

import org.openl.binding.IBoundNode;
import org.openl.types.IOpenClass;
import org.openl.vm.IRuntimeEnv;

/**
 * An expression of constants computed when the rules compile, such as {@code 1000 * 0.12} or {@code "A" + "-"}.
 *
 * <p>It gives its value on every run without computing it again. The value is immutable, so every run shares it.
 *
 * <p>The computed expression stays its child for the tools that read the rules, such as the links and the
 * dependencies shown in OpenL Studio. Rules compiled only to be executed do not keep it.
 *
 * @author Yury Molchan
 */
@Getter
public final class ConstantBoundNode extends ABoundNode {

    private final @Nullable Object value;
    private final IOpenClass type;

    ConstantBoundNode(IBoundNode expression, @Nullable Object value, boolean keepExpression) {
        this(expression, value, expression.getType(), keepExpression);
    }

    /** The constant converted to another type: the value is the converted one already. */
    ConstantBoundNode(IBoundNode constant, @Nullable Object value, IOpenClass type, boolean keepExpression) {
        super(constant.getSyntaxNode(), keepExpression ? new IBoundNode[]{constant} : IBoundNode.EMPTY);
        this.value = value;
        this.type = type;
    }

    @Override
    protected @Nullable Object evaluateRuntime(IRuntimeEnv env) {
        return value;
    }

    /** Whether the node is a literal or an expression of constants computed already. */
    public static boolean isConstant(@Nullable IBoundNode node) {
        return node instanceof LiteralBoundNode || node instanceof ConstantBoundNode;
    }

    /** The value of a literal or of a computed expression of constants. */
    public static @Nullable Object valueOf(IBoundNode constant) {
        return constant instanceof LiteralBoundNode literal ? literal.getValue()
                : ((ConstantBoundNode) constant).getValue();
    }
}
