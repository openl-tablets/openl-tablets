/*
 * Created on Jun 3, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.binding.exception;

import java.io.Serial;

import org.openl.exception.OpenLCompilationException;
import org.openl.types.IOpenClass;
import org.openl.types.StaticOpenClass;

/**
 * @author snshor
 */
public class FieldNotFoundException extends OpenLCompilationException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String fieldName;

    private final transient IOpenClass type;

    public FieldNotFoundException(String msg, String fieldName, IOpenClass type) {
        super(msg);
        this.fieldName = fieldName;
        this.type = type;
    }

    @Override
    public String getMessage() {
        var sb = new StringBuilder();
        if (super.getMessage() != null) {
            sb.append(super.getMessage());
        }

        sb.append(type != null && type.isStatic() ? "Static Field '" : "Field '");
        sb.append(fieldName).append("' is not found");
        if (type != null) {
            sb.append(" in type '")
                    .append(type instanceof StaticOpenClass soc ? soc.getDelegate().getName()
                            : type.getName())
                    .append('\'');
        }
        sb.append('.');
        return sb.toString();
    }
}
