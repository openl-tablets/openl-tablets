package org.openl.binding.impl;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Set;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.jspecify.annotations.Nullable;

import org.openl.binding.IBindingContext;
import org.openl.binding.IBoundNode;
import org.openl.binding.impl.method.AOpenMethodDelegator;
import org.openl.rules.operator.Comparison;
import org.openl.rules.operator.Operators;
import org.openl.syntax.ISyntaxNode;
import org.openl.types.IMethodCaller;
import org.openl.types.java.JavaOpenMethod;
import org.openl.util.ClassUtils;
import org.openl.vm.SimpleRuntimeEnv;

/**
 * Computes the constant parts of an expression when the rules compile, so no run computes them again.
 *
 * <p>An operator whose operands are all constants is computed once: {@code 1000 * 0.12} becomes {@code 120.0}. The
 * operator the engine would call at runtime computes it, so the result keeps its type, its precision and its handling
 * of an empty value. Nested expressions are computed from the inside out.
 *
 * <p>The constants of a chain of {@code *}, or of {@code +} and {@code -}, are joined into one:
 * {@code days * 24 * 60} becomes {@code days * 1440}. A chain is joined only when every part of it is of one exact
 * type, a whole number or a {@code BigInteger} or a {@code BigDecimal}, where the order of the operations never
 * changes the result. A chain of {@code double} values, which round after every step, is left as it is.
 *
 * <p>Only the built-in operators are computed. An operator that fails on its constants, such as a division of whole
 * numbers by zero, is left to fail at runtime and reported with a warning. A result that a rule could change, such as
 * a date, is not shared between the runs, so its expression is left as it is.
 *
 * @author Yury Molchan
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ConstantFolding {

    private static final String ADD = "add";
    private static final String SUBTRACT = "subtract";
    private static final String MULTIPLY = "multiply";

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

    /** The types whose {@code +}, {@code -} and {@code *} give the same result in any order of the operations. */
    private static final Set<Class<?>> EXACT = Set
            .of(Integer.class, Long.class, BigInteger.class, BigDecimal.class);

    /**
     * Computes an operator of a built-in method when all its operands are constants.
     *
     * @return the computed constant, or the given node when it is not computed
     */
    static IBoundNode fold(MethodBoundNode node, IBindingContext bindingContext) {
        return isBuiltIn(node.getMethodCaller()) ? compute(node, bindingContext) : node;
    }

    /**
     * Computes a node that calls no method, such as a logical operator, when all its operands are constants.
     *
     * @return the computed constant, or the given node when it is not computed
     */
    static IBoundNode compute(IBoundNode node, IBindingContext bindingContext) {
        if (bindingContext.isBoundAsWritten()) {
            return node;
        }
        for (var child : node.getChildren()) {
            if (!ConstantBoundNode.isConstant(child)) {
                return node;
            }
        }
        try {
            var value = node.evaluate(new SimpleRuntimeEnv());
            return value == null || IMMUTABLE.contains(value.getClass())
                    ? new ConstantBoundNode(node, value, !bindingContext.isExecutionMode())
                    : node;
        } catch (RuntimeException e) {
            BindHelper.processWarn("The expression always fails: %s".formatted(reasonOf(e)),
                    node.getSyntaxNode(),
                    bindingContext);
            return node;
        }
    }

    private static String reasonOf(Throwable failure) {
        var cause = ExceptionUtils.getRootCause(failure);
        return cause.getMessage() == null ? cause.toString() : cause.getMessage();
    }

    /**
     * Joins the constant of an operator with the constant of its operand, when both are parts of one chain of an
     * exact type: {@code (days * 24) * 60} becomes {@code days * 1440}.
     *
     * @param operator the name of the operator method: {@code add}, {@code subtract} or {@code multiply}
     * @param unjoined the method the operator binds to when its chain is not joined
     * @return the joined chain, or {@code null} when the operator starts or continues no such chain
     */
    static @Nullable IBoundNode join(ISyntaxNode node,
                                     String operator,
                                     IBoundNode b1,
                                     IBoundNode b2,
                                     IMethodCaller unjoined,
                                     IBindingContext bindingContext) {
        var chainLeft = ConstantBoundNode.isConstant(b2);
        var chain = chainLeft ? b1 : b2;
        var constant = chainLeft ? b2 : b1;
        if (bindingContext.isBoundAsWritten() || !ConstantBoundNode.isConstant(constant)
                || !(chain instanceof BinaryOpNode inner)
                || !isBuiltIn(unjoined)
                || !isBuiltIn(inner.getMethodCaller())) {
            return null;
        }
        var innerOperator = inner.getMethodCaller().getMethod().getName();
        var variableLeft = ConstantBoundNode.isConstant(inner.getChildren()[1]);
        var variable = inner.getChildren()[variableLeft ? 0 : 1];
        var innerConstant = inner.getChildren()[variableLeft ? 1 : 0];
        if (!ConstantBoundNode.isConstant(innerConstant) || ConstantBoundNode.isConstant(variable)
                || !isSameExactType(variable, innerConstant, constant, inner)
                || !isOneChain(operator, innerOperator)) {
            return null;
        }
        var joined = MULTIPLY.equals(operator)
                ? product(node, variable, variableLeft, innerConstant, constant, bindingContext)
                : sum(node,
                        new Chain(variable, variableLeft, SUBTRACT.equals(innerOperator), innerConstant),
                        chainLeft,
                        SUBTRACT.equals(operator),
                        constant,
                        bindingContext);
        return joined != null && joined.getType().equals(unjoined.getMethod().getType()) ? joined : null;
    }

    private static boolean isOneChain(String operator, String innerOperator) {
        return MULTIPLY.equals(operator) ? MULTIPLY.equals(innerOperator)
                : (ADD.equals(operator) || SUBTRACT.equals(operator))
                        && (ADD.equals(innerOperator) || SUBTRACT.equals(innerOperator));
    }

    private static boolean isSameExactType(IBoundNode... nodes) {
        var type = exactTypeOf(nodes[0]);
        if (type == null) {
            return false;
        }
        for (var node : nodes) {
            if (exactTypeOf(node) != type) {
                return false;
            }
        }
        return true;
    }

    /** The exact type of the node, a primitive one as its wrapper, or {@code null} for any other type. */
    private static @Nullable Class<?> exactTypeOf(IBoundNode node) {
        var type = ClassUtils.primitiveToWrapper(node.getType().getInstanceClass());
        return type != null && EXACT.contains(type) ? type : null;
    }

    private static @Nullable IBoundNode product(ISyntaxNode node,
                                                IBoundNode variable,
                                                boolean variableLeft,
                                                IBoundNode c1,
                                                IBoundNode c2,
                                                IBindingContext bindingContext) {
        var constant = constant(node, MULTIPLY, c1, c2, bindingContext);
        return constant == null ? null : chain(node, MULTIPLY, variable, variableLeft, constant, bindingContext);
    }

    /**
     * Joins the constants of a chain of {@code +} and {@code -}. The chain is the variable and the two constants, each
     * added or subtracted: the constants are joined by the signs they have, and the variable keeps its own.
     */
    private static @Nullable IBoundNode sum(ISyntaxNode node,
                                            Chain inner,
                                            boolean chainLeft,
                                            boolean subtract,
                                            IBoundNode c2,
                                            IBindingContext bindingContext) {
        // c2 - (...) changes the signs of the variable and of its constant
        var negated = subtract && !chainLeft;
        var minusVariable = (inner.subtract() && !inner.variableLeft()) != negated;
        var minusC1 = (inner.subtract() && inner.variableLeft()) != negated;
        var minusC2 = subtract && chainLeft;
        if (minusC1 && minusC2) {
            // x - c1 - c2 is x - (c1 + c2)
            var constant = minusVariable ? null : constant(node, ADD, inner.constant(), c2, bindingContext);
            return constant == null ? null
                    : chain(node, SUBTRACT, inner.variable(), true, constant, bindingContext);
        }
        IBoundNode constant;
        if (!minusC1 && !minusC2) {
            constant = constant(node, ADD, inner.constant(), c2, bindingContext);
        } else if (minusC2) {
            constant = constant(node, SUBTRACT, inner.constant(), c2, bindingContext);
        } else {
            constant = constant(node, SUBTRACT, c2, inner.constant(), bindingContext);
        }
        if (constant == null) {
            return null;
        }
        return minusVariable ? chain(node, SUBTRACT, inner.variable(), false, constant, bindingContext)
                : chain(node, ADD, inner.variable(), inner.variableLeft(), constant, bindingContext);
    }

    /** The joined constant, or {@code null} when the constants are not computed to one of their own type. */
    private static @Nullable IBoundNode constant(ISyntaxNode node,
                                                 String operator,
                                                 IBoundNode c1,
                                                 IBoundNode c2,
                                                 IBindingContext bindingContext) {
        // The author did not write this operation: what a rejected one warns about is not reported
        bindingContext.pushMessages();
        var constant = BinaryOperatorNodeBinder.bindOperator(node, operator, c1, c2, bindingContext);
        var messages = bindingContext.popMessages();
        if (constant instanceof ConstantBoundNode && isSameExactType(c1, constant)) {
            bindingContext.addMessages(messages);
            return constant;
        }
        return null;
    }

    /** The variable with the joined constant, on the side of the operator it had its own constant on. */
    private static @Nullable IBoundNode chain(ISyntaxNode node,
                                              String operator,
                                              IBoundNode variable,
                                              boolean variableLeft,
                                              IBoundNode constant,
                                              IBindingContext bindingContext) {
        var chain = variableLeft
                ? BinaryOperatorNodeBinder.bindOperator(node, operator, variable, constant, bindingContext)
                : BinaryOperatorNodeBinder.bindOperator(node, operator, constant, variable, bindingContext);
        return chain instanceof BinaryOpNode joined && isBuiltIn(joined.getMethodCaller()) ? chain : null;
    }

    /** Whether the method is a built-in operator, which gives the same result for the same operands. */
    private static boolean isBuiltIn(IMethodCaller caller) {
        var method = AOpenMethodDelegator.unwrap(caller.getMethod());
        if (!(method instanceof JavaOpenMethod javaMethod)) {
            return false;
        }
        var declaringClass = javaMethod.getJavaMethod().getDeclaringClass();
        return declaringClass == Operators.class || declaringClass == Comparison.class;
    }

    /** A variable with a constant added to it, subtracted from it, or the variable subtracted from the constant. */
    private record Chain(IBoundNode variable, boolean variableLeft, boolean subtract, IBoundNode constant) {
    }
}
