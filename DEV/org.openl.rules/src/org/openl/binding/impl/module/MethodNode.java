package org.openl.binding.impl.module;

import org.openl.binding.IBindingContext;
import org.openl.binding.IBoundMethodNode;
import org.openl.binding.IBoundNode;
import org.openl.binding.IMemberBoundNode;
import org.openl.binding.impl.ABoundNode;
import org.openl.binding.impl.ANodeBinder;
import org.openl.binding.impl.ControlSignalReturn;
import org.openl.exception.OpenLRuntimeException;
import org.openl.syntax.ISyntaxNode;
import org.openl.types.IOpenClass;
import org.openl.vm.IRuntimeEnv;

/**
 * @author snshor
 */
public class MethodNode extends ABoundNode implements IBoundMethodNode, IMemberBoundNode {

    private final DeferredMethod deferredMethod;

    public MethodNode(ISyntaxNode syntaxNode, DeferredMethod deferredMethod) {
        super(syntaxNode);
        this.deferredMethod = deferredMethod;
    }

    @Override
    public void addTo(ModuleOpenClass openClass) {
        openClass.addMethod(deferredMethod);
    }

    @Override
    protected Object evaluateRuntime(IRuntimeEnv env) {
        try {
            return children[0].evaluate(env);
        } catch (ControlSignalReturn signal) {
            return signal.getReturnValue();
        } catch (OpenLRuntimeException opex) {
            opex.pushMethodNode(this);
            throw opex;
        }
    }

    @Override
    public void finalizeBind(IBindingContext cxt) throws Exception {
        var mbc = new MethodBindingContext(deferredMethod, cxt);

        var bodyNode = deferredMethod.getMethodBodyNode();

        IBoundNode boundBodyNode = ANodeBinder.bindChildNode(bodyNode, mbc);
        deferredMethod.setMethodBodyBoundNode((IBoundMethodNode) boundBodyNode);
    }

    @Override
    public int getLocalFrameSize() {
        return 0;
    }

    @Override
    public IOpenClass getType() {
        return deferredMethod.getType();
    }

    @Override
    public void removeDebugInformation(IBindingContext cxt) throws Exception {
        // nothing to remove
    }

}
