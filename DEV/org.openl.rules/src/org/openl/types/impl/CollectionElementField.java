package org.openl.types.impl;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import lombok.Getter;

import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.util.ArrayElements;
import org.openl.vm.IRuntimeEnv;

/**
 * Element in array/list/map field
 *
 * @author PTarasevich
 */

public class CollectionElementField extends AOpenField {
    private int elementIndex;
    /** The key of the element in a map, or {@code null} for an element of an array or a list. */
    @Getter
    private Object mapKey;
    /** The field of the collection the element belongs to. */
    @Getter
    private final IOpenField field;
    private final CollectionType collectionType;

    public CollectionElementField(IOpenField field, int elementIndex, IOpenClass type, CollectionType collectionType) {
        super(getName(field.getName(), String.valueOf(elementIndex)), type);
        this.elementIndex = elementIndex;
        this.field = field;
        this.collectionType = collectionType;
    }

    public CollectionElementField(IOpenField field, Object mapKey, IOpenClass type) {
        super(getName(field.getName(), String.valueOf(mapKey)), type);
        this.mapKey = mapKey;
        this.field = field;
        this.collectionType = CollectionType.MAP;
    }

    @Override
    public Object get(Object target, IRuntimeEnv env) {
        if (target == null) {
            return getType().nullObject();
        }

        var v = field.get(target, env);
        var res = switch (collectionType) {
            case ARRAY -> getForArray(v);
            case LIST -> getForList(v);
            case MAP -> getForMap(v);
        };
        return res != null ? res : getType().nullObject();
    }

    private Object getForArray(Object v) {
        if (v == null || Array.getLength(v) < elementIndex + 1) {
            return getType().nullObject();
        }
        return ArrayElements.get(v, elementIndex);
    }

    @SuppressWarnings("unchecked")
    private Object getForList(Object v) {
        var list = (List<Object>) v;
        if (list == null || list.size() < elementIndex + 1) {
            return getType().nullObject();
        }
        return list.get(elementIndex);
    }

    @SuppressWarnings("unchecked")
    private Object getForMap(Object v) {
        var map = (Map<Object, Object>) v;
        if (v == null) {
            return getType().nullObject();
        }
        return map.get(mapKey);
    }

    @Override
    public void set(Object target, Object value, IRuntimeEnv env) {
        if (target == null) {
            return;
        }
        var v = field.get(target, env);
        switch (collectionType) {
            case ARRAY -> setForArray(target, value, env, v);
            case LIST -> setForList(target, value, env, v);
            case MAP -> setForMap(target, value, env, v);
        }
    }

    private void setForArray(Object target, Object value, IRuntimeEnv env, Object v) {
        if (v == null) {
            Object array = Array.newInstance(this.getType().getInstanceClass(), elementIndex + 1);
            ArrayElements.set(array, elementIndex, value);

            setIntoTarget(target, array, env);
        } else if (Array.getLength(v) < elementIndex + 1) {
            Object newArray = Array.newInstance(this.getType().getInstanceClass(), elementIndex + 1);

            var oldArryLeng = Array.getLength(v);
            for (var i = 0; i < oldArryLeng; i++) {
                ArrayElements.set(newArray, i, ArrayElements.get(v, i));
            }

            ArrayElements.set(newArray, elementIndex, value);
            setIntoTarget(target, newArray, env);
        } else {
            ArrayElements.set(v, elementIndex, value);
        }
    }

    @SuppressWarnings("unchecked")
    private void setForList(Object target, Object value, IRuntimeEnv env, Object v) {
        if (v == null) {
            var list = new ArrayList<>();
            while (list.size() <= elementIndex) {
                list.add(getType().nullObject());
            }
            list.set(elementIndex, value);
            setIntoTarget(target, list, env);
        } else {
            var list = (List<Object>) v;
            while (list.size() <= elementIndex) {
                list.add(getType().nullObject());
            }
            list.set(elementIndex, value);
        }
    }

    @SuppressWarnings("unchecked")
    private void setForMap(Object target, Object value, IRuntimeEnv env, Object v) {
        if (v == null) {
            var map = new HashMap<>();
            map.put(mapKey, value);
            setIntoTarget(target, map, env);
        } else {
            var map = (Map<Object, Object>) v;
            map.put(mapKey, value);
        }
    }

    @Override
    public boolean isWritable() {
        return true;
    }

    private static String getName(String name, String index) {
        return (name + "[" + index + "]").intern();
    }

    private void setIntoTarget(Object target, Object v, IRuntimeEnv env) {
        field.set(target, v, env);
    }

}
