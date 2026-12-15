package org.openl.binding.impl.module;

import java.lang.reflect.Array;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Delegate;

import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.util.ArrayElements;
import org.openl.util.OpenClassUtils;
import org.openl.vm.IRuntimeEnv;

@RequiredArgsConstructor
public class ArrayOpenField implements IOpenField {

    /** The field of an element that the field reads from every element of the array. */
    @Delegate(excludes = NotForwarded.class)
    @Getter
    private final IOpenField field;
    private IOpenClass type;
    private final int dimension;

    @Override
    public Object get(Object target, IRuntimeEnv env) {
        return processArray(target, env, getType());
    }

    private Object processArray(Object target, IRuntimeEnv env, IOpenClass type) {
        var componentClass = OpenClassUtils.requireComponentClass(type);
        var length = Array.getLength(target);
        Object arrayResult = Array.newInstance(OpenClassUtils.requireInstanceClass(componentClass), length);
        for (var i = 0; i < length; i++) {
            Object arrayElement = ArrayElements.get(target, i);
            if (componentClass.isArray()) {
                arrayElement = processArray(arrayElement, env, componentClass);
            } else {
                arrayElement = field.get(arrayElement, env);
            }
            ArrayElements.set(arrayResult, i, arrayElement);
        }
        return arrayResult;
    }

    @Override
    public IOpenClass getType() {
        if (type == null) {
            type = field.getType().getArrayType(dimension);
        }
        return type;
    }

    @Override
    public IOpenClass getDeclaringClass() {
        return field.getDeclaringClass().getArrayType(dimension);
    }

    /** The methods the delegate is not asked for. */
    private interface NotForwarded {
        boolean isContextProperty();

        String getContextProperty();
    }
}
