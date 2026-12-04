package org.openl.types.java;

import lombok.RequiredArgsConstructor;

import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.impl.ADefaultOpenField;
import org.openl.vm.IRuntimeEnv;

@RequiredArgsConstructor
public class OpenFieldCombiner extends ADefaultOpenField {

    private final IOpenField origReadField;
    private final IOpenField origWriteField;

    @Override
    public Object get(Object target, IRuntimeEnv env) {
        return origReadField.get(target, env);
    }

    @Override
    public void set(Object target, Object value, IRuntimeEnv env) {
        origWriteField.set(target, value, env);
    }

    @Override
    public boolean isReadable() {
        return origReadField.isReadable();
    }

    @Override
    public boolean isWritable() {
        return origWriteField.isWritable();
    }

    @Override
    public IOpenClass getType() {
        return origReadField.getType();
    }

    @Override
    public IOpenClass getDeclaringClass() {
        return origReadField.getDeclaringClass();
    }

    @Override
    public String getName() {
        return origReadField.getName();
    }

    @Override
    public String toString() {
        return getName();
    }
}
