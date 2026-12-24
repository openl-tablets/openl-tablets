package org.openl.types.impl;

import java.lang.reflect.Array;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import lombok.Getter;

import org.openl.meta.IMetaInfo;
import org.openl.types.IAggregateInfo;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.java.JavaOpenClass;
import org.openl.vm.IRuntimeEnv;

public class ComponentTypeArrayOpenClass extends AOpenClass {

    @Getter
    protected final IOpenClass componentClass;
    /** The only field of an array, the same for all of them: a large module names tens of thousands of array types. */
    private static final Map<String, IOpenField> FIELDS = Collections
            .singletonMap("length", new ComponentTypeArrayLengthOpenField());
    private static final Collection<IOpenClass> OBJECT_CLASS = Set.of(JavaOpenClass.OBJECT);
    private Class<?> instanceClass;

    public static ComponentTypeArrayOpenClass createComponentTypeArrayOpenClass(IOpenClass componentClass, int dim) {
        ComponentTypeArrayOpenClass componentTypeArrayOpenClass = null;
        if (dim > 0) {
            componentTypeArrayOpenClass = new ComponentTypeArrayOpenClass(componentClass);
        }
        for (var i = 0; i < dim - 1; i++) {
            componentTypeArrayOpenClass = new ComponentTypeArrayOpenClass(componentTypeArrayOpenClass);
        }
        return componentTypeArrayOpenClass;
    }

    public ComponentTypeArrayOpenClass(IOpenClass componentClass) {
        this.componentClass = Objects.requireNonNull(componentClass, "componentClass cannot be null");
    }

    @Override
    public IAggregateInfo getAggregateInfo() {
        return DynamicArrayAggregateInfo.aggregateInfo;
    }

    @Override
    public Object newInstance(IRuntimeEnv env) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Collection<IOpenClass> superClasses() {
        return OBJECT_CLASS;
    }

    @Override
    protected Map<String, IOpenField> fieldMap() {
        return FIELDS;
    }

    @Override
    public String getDisplayName(int mode) {
        return componentClass.getDisplayName(mode) + "[]";
    }

    @Override
    public Class<?> getInstanceClass() {
        if (componentClass.getInstanceClass() != null) {
            if (instanceClass == null) {
                instanceClass = Array.newInstance(componentClass.getInstanceClass(), 0).getClass();
            }
            return instanceClass;
        }
        return null;
    }

    @Override
    public boolean isAssignableFrom(IOpenClass ioc) {
        if (ioc == null || ioc.getInstanceClass() == null) {
            return false;
        }
        if (ioc.isArray()) {
            return componentClass.isAssignableFrom(ioc.getComponentClass());
        }
        var arrayClass = getInstanceClass();
        return arrayClass != null && arrayClass.isAssignableFrom(ioc.getInstanceClass());
    }

    boolean isInstance(Object instance) {
        var arrayClass = getInstanceClass();
        return arrayClass != null && arrayClass.isInstance(instance);
    }

    @Override
    public String getName() {
        return componentClass.getName() + "[]";
    }

    @Override
    public String getJavaName() {
        var componentName = componentClass.getJavaName();
        if (componentName.charAt(0) == '[') {
            return '[' + componentName;
        }
        return "[L" + componentName + ';';
    }

    @Override
    public String getPackageName() {
        return componentClass.getPackageName();
    }

    @Override
    public boolean isArray() {
        return true;
    }

    @Override
    public IMetaInfo getMetaInfo() {
        return componentClass.getMetaInfo();
    }

    static class ComponentTypeArrayLengthOpenField extends ArrayLengthOpenField {

        @Override
        public int getLength(Object target) {
            if (target == null) {
                return 0;
            }
            return Array.getLength(target);
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        var that = (ComponentTypeArrayOpenClass) o;
        return Objects.equals(componentClass, that.componentClass);
    }

    @Override
    public int hashCode() {
        return Objects.hash(componentClass);
    }

    @Override
    public String toString() {
        return getJavaName();
    }

}
