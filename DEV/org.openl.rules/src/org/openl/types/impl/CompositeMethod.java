/*
 * Created on Oct 8, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.types.impl;

import java.util.Map;
import java.util.Optional;

import lombok.Getter;
import lombok.Setter;

import org.openl.binding.BindingDependencies;
import org.openl.binding.IBoundMethodNode;
import org.openl.syntax.ISyntaxNode;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethodHeader;
import org.openl.types.IParameterDeclaration;
import org.openl.types.Invokable;
import org.openl.vm.IRuntimeEnv;

public class CompositeMethod extends ExecutableMethod {

    @Getter
    @Setter
    private IBoundMethodNode methodBodyBoundNode;
    private Boolean invokable;
    /**
     * Invoker for current method.
     */
    private Invokable invoker;

    @Getter
    @Setter
    private IOpenClass bodyType;

    public CompositeMethod(IOpenMethodHeader header, IBoundMethodNode methodBodyBoundNode) {
        super(header);
        this.methodBodyBoundNode = methodBodyBoundNode;
    }

    public boolean isInvokable() {
        return invokable != null ? invokable : (methodBodyBoundNode != null);
    }

    @Override
    public Object invoke(Object target, Object[] params, IRuntimeEnv env) {
        return initInvoker().invoke(target, params, env);
    }

    /**
     * The invoker of the method, created at the first call.
     *
     * <p>Concurrent first calls may each create one: an invoker keeps no state, so any of them does.
     */
    private Invokable initInvoker() {
        var current = invoker;
        if (current == null) {
            current = new CompositeMethodInvoker(methodBodyBoundNode, this);
            invoker = current;
        }
        return current;
    }

    public void removeDebugInformation() {
        if (methodBodyBoundNode != null) {
            ((CompositeMethodInvoker) initInvoker()).removeDebugInformation();
            invokable = methodBodyBoundNode != null;
            methodBodyBoundNode = null;
        }
        var signature = getSignature();
        if (signature instanceof MethodSignature methodSignature) {
            for (var i = 0; i < signature.getNumberOfParameters(); i++) {
                var paramDeclaration = methodSignature.getParameterDeclaration(i);
                Optional.ofNullable(paramDeclaration).ifPresent(IParameterDeclaration::removeDebugInformation);
            }
        }
    }

    public void updateDependency(BindingDependencies dependencies) {
        dependencies.visit(getMethodBodyBoundNode());
    }

    @Override
    public BindingDependencies getDependencies() {
        var dependencies = new BindingDependencies();
        updateDependency(dependencies);
        return dependencies;
    }

    @Override
    public Map<String, Object> getProperties() {
        return Map.of();
    }

    @Override
    public ISyntaxNode getSyntaxNode() {
        return null;
    }

    @Override
    public String getSourceUrl() {
        return null;
    }

}
