/*
 * Created on Jun 24, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.types.impl;

import lombok.Getter;
import lombok.Setter;

import org.openl.types.IOpenClass;
import org.openl.types.java.JavaOpenClass;

/**
 * @author snshor
 */
@Getter
public abstract class AOpenField extends ADefaultOpenField {
    private final String name;

    @Setter
    private IOpenClass type = JavaOpenClass.OBJECT;

    /** The type that declares this field, or {@code null} when no type does. */
    private final IOpenClass declaringClass;

    protected AOpenField(String name, IOpenClass type) {
        this(name, type, null);
    }

    protected AOpenField(String name, IOpenClass type, IOpenClass declaringClass) {
        this.name = name;
        this.declaringClass = declaringClass;
        if (type != null) {
            this.type = type;
        }
    }

    @Override
    public String getDisplayName(int mode) {
        return name;
    }

    @Override
    public String toString() {
        return name;
    }
}
