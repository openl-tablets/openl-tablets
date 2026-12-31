package org.openl.binding.impl;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Set;

import lombok.Getter;
import org.jspecify.annotations.Nullable;

import org.openl.binding.IBindingContext;
import org.openl.binding.IBoundNode;
import org.openl.rules.constants.ConstantOpenField;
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

    /** The types of the values that nothing can change, so every run may share one. */
    private static final Set<Class<?>> IMMUTABLE = Set.of(String.class,
            Boolean.class,
            Character.class,
            Byte.class,
            Short.class,
            Integer.class,
            Long.class,
            Float.class,
            Double.class,
            BigInteger.class,
            BigDecimal.class);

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

    /**
     * Whether the node is a literal, an expression of constants computed already, or a value of a Constants table
     * that nothing can change.
     */
    public static boolean isConstant(@Nullable IBoundNode node) {
        return node instanceof LiteralBoundNode || node instanceof ConstantBoundNode || tableConstantOf(node) != null;
    }

    /** The value of a literal, of a computed expression of constants or of a constant of a Constants table. */
    public static @Nullable Object valueOf(IBoundNode constant) {
        if (constant instanceof LiteralBoundNode literal) {
            return literal.getValue();
        }
        var tableConstant = tableConstantOf(constant);
        return tableConstant != null ? tableConstant.getValue() : ((ConstantBoundNode) constant).getValue();
    }

    /**
     * The constant with the value built from it, of the given type. A literal gives a literal. Any other constant
     * stays the child of the new one for the tools that read the rules, unless the rules compile for execution only.
     */
    public static IBoundNode built(IBoundNode constant,
                                   @Nullable Object value,
                                   IOpenClass type,
                                   IBindingContext bindingContext) {
        return constant instanceof LiteralBoundNode ? new LiteralBoundNode(constant.getSyntaxNode(), value, type)
                : new ConstantBoundNode(constant, value, type, !bindingContext.isExecutionMode());
    }

    /** Whether nothing can change the value, so every run may share it. A {@code null} is such a value. */
    static boolean isImmutable(@Nullable Object value) {
        return value == null || IMMUTABLE.contains(value.getClass());
    }

    /** Whether nothing can change a value of the type, so a function that gives one gives no part of its arguments. */
    static boolean isImmutable(Class<?> type) {
        return type.isPrimitive() || IMMUTABLE.contains(type);
    }

    /**
     * The constant of a Constants table the node reads, or {@code null} when it reads none. A constant whose value
     * a rule could change, such as a date or an array, or which has no value, is not taken.
     */
    private static @Nullable ConstantOpenField tableConstantOf(@Nullable IBoundNode node) {
        var constant = tableField(node);
        if (constant == null || constant.isDateArray()) {
            return null;
        }
        var value = constant.getValue();
        return value != null && isImmutable(value) ? constant : null;
    }

    static @Nullable ConstantOpenField dateArrayOf(IBoundNode node) {
        var constant = tableField(node);
        return constant != null && constant.isDateArray() ? constant : null;
    }

    private static @Nullable ConstantOpenField tableField(@Nullable IBoundNode node) {
        return node instanceof FieldBoundNode field && field.getTargetNode() == null && field.getDims() == 0
                && field.getBoundField() instanceof ConstantOpenField constant ? constant : null;
    }
}
