package org.openl.rules.binding;

import java.lang.reflect.Array;
import java.util.StringJoiner;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.binding.IBindingContext;
import org.openl.binding.IBoundNode;
import org.openl.binding.impl.ArrayInitializerNode;
import org.openl.binding.impl.BindHelper;
import org.openl.binding.impl.ConstantBoundNode;
import org.openl.binding.impl.LiteralBoundNode;
import org.openl.binding.impl.cast.CompiledValueCast;
import org.openl.binding.impl.method.AOpenMethodDelegator;
import org.openl.binding.impl.method.VarArgsOpenMethod;
import org.openl.rules.annotations.CompiledValue;
import org.openl.types.IMethodCaller;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;
import org.openl.util.ArrayElements;
import org.openl.vm.SimpleRuntimeEnv;

/**
 * Builds the values that a call writes as constants, when the rules compile.
 *
 * <p>Such a value is an argument for a parameter of a type marked with {@link CompiledValue}, such as the pattern of
 * {@code like} or of a date. One written as a constant is built once and the call keeps the built value, so no run
 * builds it again. A constant the type does not accept fails every call: it is reported as a compilation error on the
 * argument, and the call is left as it is.
 *
 * <p>A constant is a literal, a value of a Constants table, an expression of them, such as {@code "[A-Z]" + "*"},
 * or an array written with constants only, such as {@code new int[] {1, 2}}. Such an array is written in the call
 * itself, so nothing else refers to it. An argument passed through a variable or returned by another rule is known
 * at runtime alone, so its value is built when the call runs.
 *
 * @author Yury Molchan
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class CompiledArguments {

    /**
     * Replaces the constants with the values built from them and reports the invalid ones.
     *
     * @param caller    the method the call binds to
     * @param arguments the bound arguments of the call
     * @return the arguments with the built values, or the given array when no value is built
     */
    public static IBoundNode[] build(IMethodCaller caller, IBoundNode[] arguments, IBindingContext bindingContext) {
        if (bindingContext.isBoundAsWritten()) {
            return arguments;
        }
        var method = AOpenMethodDelegator.unwrap(caller.getMethod());
        var types = method.getSignature().getParameterTypes();
        var firstVarArg = firstVarArgOf(caller.getMethod());
        var count = firstVarArg < 0 ? Math.min(types.length, arguments.length) : arguments.length;
        var built = arguments;
        for (var i = 0; i < count; i++) {
            // Each of the last arguments of a call with a variable number of them is an element of the last parameter
            var type = firstVarArg < 0 || i < firstVarArg ? types[i] : types[types.length - 1].getComponentClass();
            var value = build(arguments[i], type, method.getName(), bindingContext);
            if (value != null) {
                built = built == arguments ? arguments.clone() : built;
                built[i] = value;
            }
        }
        return built;
    }

    /** The position of the first argument that goes into the array of the last parameter, or -1 when none does. */
    private static int firstVarArgOf(IOpenMethod method) {
        var wrapped = method;
        while (wrapped instanceof AOpenMethodDelegator delegator) {
            if (wrapped instanceof VarArgsOpenMethod varArgs) {
                return varArgs.getIndexOfFirstVarArg();
            }
            wrapped = delegator.getDelegate();
        }
        return -1;
    }

    /** The built value, or {@code null} when the argument is no constant of a compiled value or is not valid. */
    private static @Nullable IBoundNode build(IBoundNode argument,
                                              IOpenClass type,
                                              String function,
                                              IBindingContext bindingContext) {
        var valueType = type.getInstanceClass();
        var compiled = valueType == null ? null : valueType.getAnnotation(CompiledValue.class);
        var constant = compiled == null ? null : constantOf(argument);
        if (constant != null
                && bindingContext.getCast(argument.getType(), type) instanceof CompiledValueCast cast) {
            try {
                return built(argument, cast.build(constant), type, bindingContext);
            } catch (IllegalArgumentException e) {
                var message = "%s '%s' of the function '%s' is not valid: %s."
                        .formatted(compiled.value(), textOf(constant), function, reasonOf(e));
                BindHelper.processError(message, argument.getSyntaxNode(), bindingContext);
            }
        }
        return null;
    }

    /** The argument with the built value: an array as a literal, which nothing reads into. */
    private static IBoundNode built(IBoundNode argument,
                                    @Nullable Object value,
                                    IOpenClass type,
                                    IBindingContext bindingContext) {
        return argument instanceof ArrayInitializerNode ? new LiteralBoundNode(argument.getSyntaxNode(), value, type)
                : ConstantBoundNode.built(argument, value, type, bindingContext);
    }

    /**
     * The value of a literal, of an expression of literals or of an array written with constants only, or
     * {@code null} for any other argument. The array is a new one, which nothing else refers to.
     */
    private static @Nullable Object constantOf(IBoundNode argument) {
        if (ConstantBoundNode.isConstant(argument)) {
            return ConstantBoundNode.valueOf(argument);
        }
        return argument instanceof ArrayInitializerNode array && array.isConstant()
                ? array.evaluate(new SimpleRuntimeEnv())
                : null;
    }

    /** The constant as the message shows it: an array as its elements in braces. */
    private static String textOf(Object constant) {
        if (!constant.getClass().isArray()) {
            return String.valueOf(constant);
        }
        var elements = new StringJoiner(", ", "{", "}");
        for (var i = 0; i < Array.getLength(constant); i++) {
            var element = ArrayElements.get(constant, i);
            elements.add(element == null ? "null" : textOf(element));
        }
        return elements.toString();
    }

    /** The reason as a sentence without its full stop: the message ends with one. */
    private static String reasonOf(IllegalArgumentException e) {
        var reason = e.getMessage() == null ? e.toString() : e.getMessage();
        return reason.endsWith(".") ? reason.substring(0, reason.length() - 1) : reason;
    }
}
