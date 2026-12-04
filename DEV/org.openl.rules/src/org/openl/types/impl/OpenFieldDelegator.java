/*
 * Created on Jul 1, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.types.impl;

import lombok.Getter;
import lombok.experimental.Delegate;

import org.openl.types.IOpenField;

/**
 * @author snshor
 */
public class OpenFieldDelegator implements IOpenField {
    @Delegate(excludes = NotForwarded.class)
    @Getter
    protected final IOpenField delegate;

    public OpenFieldDelegator(IOpenField field) {
        this.delegate = field;
    }

    @Override
    public boolean equals(Object obj) {
        if (obj == null) {
            return false;
        }
        if (obj == this) {
            return true;
        }

        if (obj instanceof OpenFieldDelegator d) {
            return delegate.equals(d.delegate);
        }

        if (obj instanceof IOpenField f) {
            return delegate.equals(f);
        }

        return super.equals(obj);
    }

    @Override
    public int hashCode() {
        return delegate.hashCode();
    }

    @Override
    public String toString() {
        return delegate.toString();
    }

    /** The methods the delegate is not asked for. */
    private interface NotForwarded {
        boolean isContextProperty();

        String getContextProperty();
    }
}
