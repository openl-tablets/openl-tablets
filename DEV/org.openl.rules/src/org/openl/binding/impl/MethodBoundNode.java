package org.openl.binding.impl;

import org.jspecify.annotations.Nullable;

import org.openl.binding.BindingDependencies;
import org.openl.binding.IBoundNode;
import org.openl.exception.OpenLRuntimeException;
import org.openl.syntax.ISyntaxNode;
import org.openl.types.IMethodCaller;
import org.openl.types.IOpenClass;
import org.openl.types.impl.CastingMethodCaller;
import org.openl.vm.IRuntimeEnv;

/**
 * @author snshor
 */
public class MethodBoundNode extends ATargetBoundNode {

    protected final IMethodCaller boundMethod;
    /** The call of the method when it takes the arguments without an array of them. */
    final @Nullable StaticCall staticCall;

    public MethodBoundNode(ISyntaxNode syntaxNode, IMethodCaller methodCaller, IBoundNode... child) {
        this(syntaxNode, null, methodCaller, child);
    }

    public MethodBoundNode(ISyntaxNode syntaxNode,
                           IBoundNode targetNode, IMethodCaller methodCaller, IBoundNode... child) {
        super(syntaxNode, targetNode, child);
        this.boundMethod = methodCaller;
        this.staticCall = StaticCall.of(methodCaller, children);
    }

    @Override
    protected Object evaluateRuntime(IRuntimeEnv env) {
        try {
            var target = getTarget(env);
            if (staticCall != null) {
                return staticCall.evaluate(env);
            }
            var pars = evaluateChildren(env);
            if (target == null && !(boundMethod instanceof TypeBindingContext.LocalVarMethodCaller)
                    && !boundMethod.getMethod().isStatic()) {
                return getType().nullObject();
            }
            return invokeWithOwnArguments(target, pars, env);
        } catch (ControlSignalReturn signal) {
            return signal.getReturnValue();
        } catch (OpenLRuntimeException opex) {
            opex.pushMethodNode(this);
            throw opex;
        }

    }

    @Override
    public IOpenClass getType() {
        return boundMethod.getMethod().getType();
    }

    @Override
    public void updateDependency(BindingDependencies dependencies) {
        dependencies.addMethodDependency(boundMethod.getMethod(), this);
    }

    /** Whether the call and its conversions leave the arguments intact and return an immutable value. */
    public boolean canShareArguments() {
        // A simple assignment writes its target without calling a method.
        if (boundMethod == null) {
            return false;
        }
        var type = getType().getInstanceClass();
        return type != null && ConstantBoundNode.isImmutable(type) && ConstantFolding.isRepeatable(this);
    }

    public IMethodCaller getMethodCaller() {
        return boundMethod;
    }

    /**
     * Calls the bound method with arguments made for this call only.
     *
     * <p>A method that converts its arguments converts them in the given array instead of a copy of it. The caller
     * passes an array nothing else refers to and reads it no more.
     */
    protected final Object invokeWithOwnArguments(Object target, Object[] args, IRuntimeEnv env) {
        if (boundMethod instanceof CastingMethodCaller caller) {
            return caller.invokeWithOwnArguments(target, args, env);
        }
        return boundMethod.invoke(target, args, env);
    }

    protected Object[] evaluateChildren(IRuntimeEnv env) {
        if (children == null || children == EMPTY) {
            return EMPTY_RESULT;
        }

        Object[] ch = new Object[children.length];

        for (var i = 0; i < ch.length; i++) {
            ch[i] = children[i].evaluate(env);
        }

        return ch;
    }
}
