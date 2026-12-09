/*
 * Created on Mar 9, 2004
 *
 * Developed by OpenRules Inc. 2003-2004
 */

package org.openl.types.impl;

import java.lang.reflect.Array;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.IOpenIndex;
import org.openl.util.ArrayElements;
import org.openl.util.IntegerValuesUtils;

@RequiredArgsConstructor
public class ArrayFieldIndex implements IOpenIndex {
    @Getter
    private final IOpenClass elementType;
    private final IOpenField indexField;

    /**
     * Returns the first element whose index field equals the index, or {@code null} when none does.
     *
     * <p>A text index of a whole number field, as in {@code person["12"]}, is compared as the number it reads. A text
     * that is no whole number matches no element. Null elements and elements without a value of the field are
     * skipped.
     */
    @Override
    public @Nullable Object getValue(Object container, @Nullable Object index) {
        var key = toKey(index);
        if (key == null) {
            return null;
        }
        var len = Array.getLength(container);
        for (var i = 0; i < len; i++) {
            var obj = ArrayElements.get(container, i);
            if (obj != null && key.equals(indexField.get(obj, null))) {
                return obj;
            }
        }
        return null;
    }

    private @Nullable Object toKey(@Nullable Object index) {
        var fieldClass = indexField.getType().getInstanceClass();
        if (index instanceof String text && IntegerValuesUtils.isIntegerValue(fieldClass)) {
            try {
                return IntegerValuesUtils.createNewObjectByType(fieldClass, text);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return index;
    }

    @Override
    public boolean isWritable() {
        return false;
    }

    @Override
    public void setValue(Object container, Object index, Object value) {
        throw new UnsupportedOperationException();
    }

}
