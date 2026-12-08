package org.openl.binding.exception;

import java.io.Serial;

import lombok.Getter;

import org.openl.binding.MethodUtil;
import org.openl.exception.OpenlNotCheckedException;
import org.openl.types.IOpenClass;
import org.openl.types.StaticOpenClass;

/**
 * @author snshor
 */
public class MethodNotFoundException extends OpenlNotCheckedException {

    @Serial
    private static final long serialVersionUID = -6505424809898412642L;

    /**
     * The name the method is called by.
     */
    @Getter
    private final String methodName;
    /**
     * The types of the arguments the method is called with.
     */
    @Getter
    private final transient IOpenClass[] params;
    private final transient IOpenClass target;

    public MethodNotFoundException(String methodName, IOpenClass... params) {
        this.methodName = methodName;
        this.params = params;
        this.target = null;
    }

    public MethodNotFoundException(IOpenClass target, String methodName, IOpenClass... params) {
        this.methodName = methodName;
        this.params = params;
        this.target = target;
    }

    @Override
    public String getMessage() {

        var sb = new StringBuilder();

        if (super.getMessage() != null) {
            sb.append(super.getMessage());
        }

        sb.append(target != null && target.isStatic() ? "Static method '" : "Method '");
        MethodUtil.printMethod(methodName, params, sb);
        sb.append("' is not found");

        if (target != null) {
            sb.append(" in type '")
                    .append(target instanceof StaticOpenClass soc ? soc.getDelegate().getName()
                            : target.getName())
                    .append('\'');
        }

        sb.append('.');

        return sb.toString();
    }
}
