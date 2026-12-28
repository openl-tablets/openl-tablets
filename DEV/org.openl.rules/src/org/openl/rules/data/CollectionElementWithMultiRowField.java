package org.openl.rules.data;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.List;

import lombok.Getter;
import org.jspecify.annotations.Nullable;

import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.impl.AOpenField;
import org.openl.types.impl.CollectionType;
import org.openl.util.ArrayElements;
import org.openl.vm.IRuntimeEnv;

public class CollectionElementWithMultiRowField extends AOpenField {
    @Getter
    private final IOpenField field;
    @Getter
    private final String fieldPathFromRoot;
    @Getter
    private final boolean pkField;
    @Getter
    private final CollectionType collectionType;
    private final IOpenClass arrayType;

    public CollectionElementWithMultiRowField(IOpenField field,
                                              String fieldPathFromRoot,
                                              IOpenClass type,
                                              CollectionType collectionType) {
        this(field, fieldPathFromRoot, type, collectionType, false);
    }

    public CollectionElementWithMultiRowField(IOpenField field,
                                              String fieldPathFromRoot,
                                              IOpenClass type,
                                              CollectionType collectionType,
                                              boolean pkField) {
        super(getName(field.getName()), type);
        this.field = field;
        this.pkField = pkField;
        this.fieldPathFromRoot = fieldPathFromRoot;
        this.collectionType = collectionType;
        this.arrayType = field.getType().getComponentClass();
    }

    @Override
    public Object get(Object target, IRuntimeEnv env) {
        if (target == null) {
            return getType().nullObject();
        }

        var context = (DatatypeArrayMultiRowElementContext) env.getLocalFrame()[0];
        var elementIndex = context.getIndex(fieldPathFromRoot, target);

        Object res = null;
        var v = getElements(target, context, env);
        if (collectionType.isArray()) {
            res = getForArray(elementIndex, v);
        }
        if (collectionType.isList()) {
            res = getForList(elementIndex, v);
        }
        return res != null ? res : getType().nullObject();
    }

    private Object getForArray(int elementIndex, Object arr) {
        if (arr == null || Array.getLength(arr) < elementIndex + 1) {
            return getType().nullObject();
        }
        return ArrayElements.get(arr, elementIndex);
    }

    @SuppressWarnings("unchecked")
    private Object getForList(int elementIndex, Object v) {
        var list = (List<Object>) v;
        if (v == null || list.size() < elementIndex + 1) {
            return getType().nullObject();
        }
        return list.get(elementIndex);
    }

    @Override
    public void set(Object target, Object value, IRuntimeEnv env) {
        if (target == null) {
            return;
        }

        var context = (DatatypeArrayMultiRowElementContext) env.getLocalFrame()[0];
        var v = getElements(target, context, env);
        var elementIndex = context.getIndex(fieldPathFromRoot, target);
        if (collectionType.isArray()) {
            setForArray(target, value, env, v, elementIndex);
        }
        if (collectionType.isList()) {
            setForList(target, value, env, v, elementIndex);
        }

    }

    private void setForArray(Object target, Object value, IRuntimeEnv env, Object v, int elementIndex) {
        if (v == null) {
            if (!isPkField()) {
                // the element keeps its index, as in a list
                Object array = Array.newInstance(this.getType().getInstanceClass(), elementIndex + 1);
                ArrayElements.set(array, elementIndex, value);
                setIntoTarget(target, array, env);
            }
        } else if (Array.getLength(v) < elementIndex + 1) {
            Object newArray = Array.newInstance(arrayType.getInstanceClass(), elementIndex + 1);

            var oldArryLeng = Array.getLength(v);
            for (var i = 0; i < oldArryLeng; i++) {
                ArrayElements.set(newArray, i, ArrayElements.get(v, i));
            }
            if (!isPkField()) {
                ArrayElements.set(newArray, elementIndex, value);
                setIntoTarget(target, newArray, env);
            }
        } else if (!isPkField()) {
            ArrayElements.set(v, elementIndex, value);
        }
    }

    @SuppressWarnings("unchecked")
    private void setForList(Object target, Object value, IRuntimeEnv env, Object v, int elementIndex) {
        if (v == null) {
            if (!isPkField()) {
                var list = new ArrayList<>();
                while (list.size() <= elementIndex) {
                    list.add(getType().nullObject());
                }
                list.set(elementIndex, value);
                setIntoTarget(target, list, env);
            }
        } else {
            var list = (List<Object>) v;
            while (list.size() <= elementIndex) {
                list.add(getType().nullObject());
            }
            if (!isPkField()) {
                list.set(elementIndex, value);
            }
        }
    }

    @Override
    public boolean isWritable() {
        return true;
    }

    private static String getName(String name) {
        return name + "[]";
    }

    /** The elements of the collection. The default ones give place to those a test case expects. */
    private @Nullable Object getElements(Object target, DatatypeArrayMultiRowElementContext context, IRuntimeEnv env) {
        var elements = field.get(target, env);
        var isDefault = context.getExpectedElements(fieldPathFromRoot) != null && !context.isValueOfRows(elements);
        return isDefault ? null : elements;
    }

    private void setIntoTarget(Object target, Object array, IRuntimeEnv env) {
        field.set(target, array, env);
        var context = (DatatypeArrayMultiRowElementContext) env.getLocalFrame()[0];
        if (context.getExpectedElements(fieldPathFromRoot) != null) {
            context.addValueOfRows(array);
        }
    }

}
