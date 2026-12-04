/*
 * Created on Jul 28, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.binding.impl.module;

import lombok.Getter;
import lombok.Setter;

import org.openl.binding.IBoundMethodNode;
import org.openl.binding.impl.ControlSignalReturn;
import org.openl.syntax.ISyntaxNode;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.impl.AMethod;
import org.openl.types.impl.OpenMethodHeader;
import org.openl.vm.IRuntimeEnv;

/**
 * @author snshor
 */
public class DeferredMethod extends AMethod {
    @Getter
    private final ISyntaxNode methodBodyNode;

    @Setter
    private IBoundMethodNode methodBodyBoundNode;

    /**
     * @param name
     * @param typeClass
     * @param declaringClass
     */
    public DeferredMethod(String name,
                          IOpenClass typeClass,
                          IMethodSignature signature,
                          IOpenClass declaringClass,
                          ISyntaxNode methodBodyNode) {
        super(new OpenMethodHeader(name, typeClass, signature, declaringClass));
        this.methodBodyNode = methodBodyNode;
    }

    @Override
    public Object invoke(Object target, Object[] params, IRuntimeEnv env) {
        try {
            env.pushThis(target);
            var runner = env.getRunner();

            return runner.run(methodBodyBoundNode, params, env);
        } catch (ControlSignalReturn e) {
            return e.getReturnValue();
        } finally {
            env.popThis();
        }

    }

    @Override
    public boolean isConstructor() {
        return false;
    }
}
