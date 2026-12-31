package org.openl.binding.impl;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.IntStream;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.jspecify.annotations.Nullable;

import org.openl.binding.IBindingContext;
import org.openl.binding.IBoundNode;
import org.openl.binding.impl.cast.CastFactory;
import org.openl.binding.impl.cast.CompiledValueCast;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.binding.impl.method.AOpenMethodDelegator;
import org.openl.rules.annotations.Pure;
import org.openl.rules.operator.Operators;
import org.openl.syntax.ISyntaxNode;
import org.openl.types.IMethodCaller;
import org.openl.types.IOpenClass;
import org.openl.types.impl.CastingMethodCaller;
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
 * <p>Only the operators and the functions marked with {@link Pure} are computed. One that fails on its constants,
 * such as a remainder of a division by zero, is left to fail at runtime and reported with a warning. A result that a
 * rule could change, such as a date, is not shared between the runs, so its expression is left as it is.
 *
 * <p>The values of a vocabulary never change after the rules compile, so {@code getValues(Colors)} is computed once
 * too. Its array could be changed by a rule, so every run gets a copy of it.
 *
 * @author Yury Molchan
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ConstantFolding {

    private static final String ADD = "add";
    private static final String SUBTRACT = "subtract";
    private static final String MULTIPLY = "multiply";

    /** The types whose {@code +}, {@code -} and {@code *} give the same result in any order of the operations. */
    private static final Set<Class<?>> EXACT = Set
            .of(Integer.class, Long.class, BigInteger.class, BigDecimal.class);

    /**
     * Computes an operator of a built-in method when all its operands are constants, and a function that gives an
     * array for types alone, as {@code getValues(Colors)} does.
     *
     * <p>A call that converts an argument by a conversion of a project is not computed: such a conversion could read
     * what changes between the runs.
     *
     * @return the computed constant, or the given node when it is not computed
     */
    static IBoundNode fold(MethodBoundNode node, IBindingContext bindingContext) {
        if (!isRepeatable(node)) {
            return node;
        }
        return isArrayOfTypes(node) ? array(node, bindingContext) : compute(node, bindingContext);
    }

    /**
     * Binds a binary operator: computes it when both its operands are constants, and converts a constant operand to
     * the type the operator takes otherwise.
     */
    static IBoundNode binary(ISyntaxNode node,
                             IBoundNode left,
                             IBoundNode right,
                             IMethodCaller caller,
                             IBindingContext bindingContext) {
        var folded = fold(new BinaryOpNode(node, left, right, caller), bindingContext);
        if (!(folded instanceof BinaryOpNode)) {
            return folded;
        }
        var call = convert(caller, new IBoundNode[]{left, right}, bindingContext);
        return call.caller() == caller ? folded
                : new BinaryOpNode(node, call.arguments()[0], call.arguments()[1], call.caller());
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
            if (!ConstantBoundNode.isConstant(child) && !isConstantArray(child)) {
                return node;
            }
        }
        try {
            var value = node.evaluate(new SimpleRuntimeEnv());
            return ConstantBoundNode.isImmutable(value)
                    ? new ConstantBoundNode(node, value, !bindingContext.isExecutionMode())
                    : node;
        } catch (RuntimeException e) {
            return failing(node, e, bindingContext);
        }
    }

    /** Leaves an expression that fails on its constants to fail at runtime, and reports it with a warning. */
    private static IBoundNode failing(IBoundNode node, RuntimeException failure, IBindingContext bindingContext) {
        BindHelper.processWarn("The expression always fails: %s".formatted(reasonOf(failure)),
                node.getSyntaxNode(),
                bindingContext);
        return node;
    }

    /**
     * Leaves the branch a constant condition always takes, in rules compiled only to be executed. The tools that
     * read the rules keep both branches.
     *
     * @return the branch, or the given node when its condition is no constant
     */
    static IBoundNode branch(IBoundNode node, IBindingContext bindingContext) {
        if (!bindingContext.isExecutionMode() || bindingContext.isBoundAsWritten()
                || !(node instanceof IfNode choice) || choice.getElseNode() == null
                || !ConstantBoundNode.isConstant(choice.getConditionNode())) {
            return node;
        }
        var taken = Boolean.TRUE.equals(ConstantBoundNode.valueOf(choice.getConditionNode())) ? choice.getThenNode()
                : choice.getElseNode();
        // A variable in place of the condition could be assigned to, which a condition never is
        return taken.getType().equals(choice.getType()) && !taken.isLvalue() ? taken : node;
    }

    private static boolean isConstantArray(IBoundNode node) {
        return node instanceof ArrayInitializerNode array && array.isConstant() || node instanceof ConstantArrayNode;
    }

    /**
     * Whether the node is a call of a pure function with types alone that {@link #fold} does not compute.
     *
     * <p>An example is {@code getValues(Holidays)} of a vocabulary of dates.
     *
     * <p>A call of a method of an object does not count, because the object can give another array on the next run.
     * An operator and an assignment do not count, because they can have no method.
     */
    private static boolean isUncomputedArrayOfTypes(IBoundNode node) {
        return node.getClass() == MethodBoundNode.class && node.getTargetNode() == null && isArrayOfTypes(node)
                && isRepeatable((MethodBoundNode) node);
    }

    /**
     * Whether the call takes types alone and gives an array, as {@code getValues(Colors)} does: a pure function
     * gives an equal array for it every time.
     */
    private static boolean isArrayOfTypes(IBoundNode node) {
        var arguments = node.getChildren();
        return arguments.length > 0 && node.getType().isArray()
                && Arrays.stream(arguments).allMatch(TypeBoundNode.class::isInstance);
    }

    /**
     * Computes the array a pure function gives for types alone and puts it in place of the call, so no run calls
     * the function again. Every run gets a copy of the array, so a rule may change the one it gets.
     *
     * <p>Only an array of texts, numbers or booleans is computed: nothing can change its elements, so the copies
     * share them. An array with any other element, an array, a date or an object of a class that extends a number,
     * is left to the call. So is a call that fails, which is reported with a warning.
     *
     * @return the computed array, or the given node when it is not computed
     */
    private static IBoundNode array(IBoundNode node, IBindingContext bindingContext) {
        if (bindingContext.isBoundAsWritten()) {
            return node;
        }
        try {
            var array = node.evaluate(new SimpleRuntimeEnv());
            return array != null && hasImmutableElements(array)
                    ? new ConstantArrayNode(node, array, !bindingContext.isExecutionMode())
                    : node;
        } catch (RuntimeException e) {
            return failing(node, e, bindingContext);
        }
    }

    /** Whether nothing can change any element of the array: each is a primitive value, a {@code null} or immutable. */
    private static boolean hasImmutableElements(Object array) {
        return !(array instanceof Object[] elements)
                || Arrays.stream(elements).allMatch(ConstantBoundNode::isImmutable);
    }

    /**
     * Builds the arrays written with constants only among the arguments of a call once, so every run passes the same
     * array: in {@code contains(new String[] {"A", "B"}, code)} the array is built when the rules compile.
     *
     * <p>A call of a pure function with types alone also gives one array to all runs. An example is
     * {@code contains(getValues(Colors), code)}. This applies to dates in a vocabulary or a Constants table.
     *
     * <p>Only a pure function that gives a text, a number or a boolean takes a shared array: it changes no argument
     * and its result holds no part of one, so nothing can change the array. An array that a conversion of a project
     * takes first is built on every run, since that conversion could change it.
     *
     * <p>If the build of an array fails, the argument does not change and the call fails at runtime.
     *
     * @return the arguments with the built arrays, or the given ones when no array is built
     */
    static IBoundNode[] share(IMethodCaller caller, IBoundNode[] arguments, IBindingContext bindingContext) {
        var method = javaMethodOf(caller);
        if (method == null || bindingContext.isBoundAsWritten() || !isPure(caller)
                || !ConstantBoundNode.isImmutable(method.getReturnType())) {
            return arguments;
        }
        var shared = arguments;
        for (var i = 0; i < arguments.length; i++) {
            var array = isSafe(conversionOf(caller, i)) ? sharedArray(arguments[i]) : null;
            if (array != null) {
                shared = shared == arguments ? arguments.clone() : shared;
                shared[i] = ConstantBoundNode.built(arguments[i], array, arguments[i].getType(), bindingContext);
            }
        }
        return shared;
    }

    /**
     * The array that the node gives on every run.
     *
     * <p>The result is {@code null} when the runs can get different arrays, or when the node fails. This method does
     * not report the failure.
     */
    private static @Nullable Object sharedArray(@Nullable IBoundNode node) {
        if (node == null) {
            return null;
        }
        var dates = ConstantBoundNode.dateArrayOf(node);
        if (dates != null) {
            return dates.getValue();
        }
        if (!isConstantArray(node) && !isUncomputedArrayOfTypes(node)) {
            return null;
        }
        try {
            return node.evaluate(new SimpleRuntimeEnv());
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Converts the constant arguments of a call to the types its method takes, so no run converts them again:
     * in {@code rate * 2} of a {@code double} rate the {@code 2} becomes {@code 2.0}.
     *
     * <p>Only the built-in conversions to an immutable value are done. A conversion that fails on its constant is
     * left to the call.
     *
     * @return the call with the converted arguments, or with the given ones when nothing is converted
     */
    static Call convert(IMethodCaller caller, IBoundNode[] arguments, IBindingContext bindingContext) {
        var types = caller.getMethod().getSignature().getParameterTypes();
        if (caller.getClass() != CastingMethodCaller.class || types.length != arguments.length) {
            return new Call(caller, arguments);
        }
        var casting = (CastingMethodCaller) caller;
        var converted = new boolean[arguments.length];
        var result = arguments;
        for (var i = 0; i < arguments.length; i++) {
            var constant = converted(arguments[i], casting.getCast(i), types[i], bindingContext);
            if (constant != null) {
                result = result == arguments ? arguments.clone() : result;
                result[i] = constant;
                converted[i] = true;
            }
        }
        return result == arguments ? new Call(caller, arguments) : new Call(casting.withConverted(converted), result);
    }

    /**
     * Converts a value to the type its place takes: a constant now, by a conversion of the engine, and any other
     * value when the rules run.
     */
    static IBoundNode cast(IBoundNode node, IOpenCast cast, IOpenClass type, IBindingContext bindingContext) {
        var constant = converted(node, cast, type, bindingContext);
        return constant != null ? constant : new CastNode(null, node, cast, type);
    }

    /** The constant converted by the cast, or {@code null} when it is not converted now. */
    private static @Nullable IBoundNode converted(IBoundNode argument,
                                                  @Nullable IOpenCast cast,
                                                  IOpenClass type,
                                                  IBindingContext bindingContext) {
        if (cast == null || bindingContext.isBoundAsWritten() || !ConstantBoundNode.isConstant(argument)
                || !CastFactory.isBuiltIn(cast)) {
            return null;
        }
        Object value;
        try {
            value = cast.convert(ConstantBoundNode.valueOf(argument));
        } catch (RuntimeException e) {
            return null;
        }
        if (!ConstantBoundNode.isImmutable(value)) {
            return null;
        }
        return ConstantBoundNode.built(argument, value, type, bindingContext);
    }

    /** The conversion the caller does of the argument at the given position, or {@code null} when it does none. */
    private static @Nullable IOpenCast conversionOf(IMethodCaller caller, int index) {
        return caller instanceof CastingMethodCaller casting ? casting.getCast(index) : null;
    }

    /**
     * Whether the conversion is known to give the same result for the same value and to change nothing: none, one of
     * the engine or the building of a compiled value.
     */
    private static boolean isSafe(@Nullable IOpenCast cast) {
        return cast == null || cast instanceof CompiledValueCast || CastFactory.isBuiltIn(cast);
    }

    /** Whether the function of the call is pure and all the conversions of its arguments are safe. */
    static boolean isRepeatable(MethodBoundNode call) {
        var caller = call.getMethodCaller();
        return isPure(caller) && IntStream.range(0, call.getChildren().length)
                .allMatch(i -> isSafe(conversionOf(caller, i)));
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

    /** Whether the method is a built-in operator, whose chain of constants can be joined. */
    private static boolean isBuiltIn(IMethodCaller caller) {
        var method = javaMethodOf(caller);
        return method != null && method.getDeclaringClass() == Operators.class;
    }

    /** Whether the method is marked as giving the same result for the same arguments. */
    private static boolean isPure(IMethodCaller caller) {
        var method = javaMethodOf(caller);
        if (method == null) {
            return false;
        }
        var own = method.getAnnotation(Pure.class);
        var mark = own != null ? own : method.getDeclaringClass().getAnnotation(Pure.class);
        return mark != null && mark.value();
    }

    /** The Java method the caller calls, or {@code null} when it calls a rule. */
    private static @Nullable Method javaMethodOf(IMethodCaller caller) {
        var method = AOpenMethodDelegator.unwrap(caller.getMethod());
        return method instanceof JavaOpenMethod javaMethod ? javaMethod.getJavaMethod() : null;
    }

    /** A method to call and the arguments to call it with. */
    @RequiredArgsConstructor
    @Getter
    @Accessors(fluent = true)
    static final class Call {
        private final IMethodCaller caller;
        private final IBoundNode[] arguments;
    }

    /** A variable with a constant added to it, subtracted from it, or the variable subtracted from the constant. */
    private record Chain(IBoundNode variable, boolean variableLeft, boolean subtract, IBoundNode constant) {
    }
}
