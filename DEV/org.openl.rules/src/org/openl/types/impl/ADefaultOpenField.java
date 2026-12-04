package org.openl.types.impl;

import org.openl.types.IMemberMetaInfo;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.vm.IRuntimeEnv;

/**
 * A field with the usual defaults: it is readable, and it is not writable, constant or static.
 *
 * <p>The field has no declaring class and no meta info, and it is displayed by its name. A subclass gives the
 * name, the type and the value, and overrides the defaults that do not suit it.
 *
 * @author Yury Molchan
 */
public abstract class ADefaultOpenField implements IOpenField {

    @Override
    public IOpenClass getDeclaringClass() {
        return null;
    }

    @Override
    public String getDisplayName(int mode) {
        return getName();
    }

    @Override
    public IMemberMetaInfo getInfo() {
        return null;
    }

    @Override
    public boolean isConst() {
        return false;
    }

    @Override
    public boolean isReadable() {
        return true;
    }

    @Override
    public boolean isStatic() {
        return false;
    }

    @Override
    public boolean isWritable() {
        return false;
    }

    @Override
    public void set(Object target, Object value, IRuntimeEnv env) {
        throw new UnsupportedOperationException();
    }
}
