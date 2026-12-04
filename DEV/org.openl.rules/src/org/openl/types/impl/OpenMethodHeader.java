package org.openl.types.impl;

import lombok.Getter;
import lombok.Setter;

import org.openl.base.INamedThing;
import org.openl.binding.MethodUtil;
import org.openl.types.IMemberMetaInfo;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethodHeader;
import org.openl.util.text.ILocation;

/**
 * @author snshor
 */
public class OpenMethodHeader implements IOpenMethodHeader {

    private final String name;
    private final IMethodSignature signature;
    @Setter
    private IOpenClass declaringClass;
    @Setter
    private IOpenClass typeClass;

    @Getter
    @Setter
    private ILocation typeLocation;
    @Getter
    @Setter
    private ILocation[] paramTypeLocations;

    public OpenMethodHeader(String name,
                            IOpenClass typeClass,
                            IMethodSignature signature,
                            IOpenClass declaringClass,
                            ILocation typeLocation,
                            ILocation[] paramTypeLocations) {
        this(name, typeClass, signature, declaringClass);
        this.typeLocation = typeLocation;
        this.paramTypeLocations = paramTypeLocations;
    }

    public OpenMethodHeader(String name, IOpenClass typeClass, IMethodSignature signature, IOpenClass declaringClass) {
        this.name = name;
        this.typeClass = typeClass;
        this.signature = signature;
        this.declaringClass = declaringClass;
    }

    @Override
    public IOpenClass getDeclaringClass() {
        return declaringClass;
    }

    @Override
    public String getDisplayName(int mode) {
        return MethodUtil.printSignature(this, mode);
    }

    @Override
    public IMemberMetaInfo getInfo() {
        return null;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public IMethodSignature getSignature() {
        return signature;
    }

    @Override
    public IOpenClass getType() {
        return typeClass;
    }

    @Override
    public boolean isStatic() {
        return false;
    }

    @Override
    public String toString() {
        return (getType() != null ? getType().getName() : "null") + ' ' + MethodUtil.printSignature(this,
                INamedThing.SHORT);
    }
}
