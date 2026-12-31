/*
 * Created on Apr 30, 2004
 *
 * Developed by OpenRules Inc 2003-2004
 */
package org.openl.domain;

import java.lang.reflect.Array;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;

import org.openl.util.ArrayElements;
import org.openl.util.DateTool;

/**
 * @author snshor
 */
public class EnumDomain<T> implements IDomain<T> {

    private final LinkedHashSet<T> index;
    private final Class<?> componentType;

    public EnumDomain(T[] elements) {
        componentType = elements == null ? Object.class : elements.getClass().getComponentType();
        index = new LinkedHashSet<>(elements == null ? List.of() : Arrays.asList(elements));
    }

    public boolean contains(T obj) {
        return index.contains(obj);
    }

    public T[] getAllObjects() {
        return (T[]) toArray(componentType);
    }

    @Override
    public Iterator<T> iterator() {
        return Collections.unmodifiableSet(index).iterator();
    }

    @Override
    public Object toArray(Class<?> componentType) {
        var values = Array.newInstance(componentType, index.size());
        var i = 0;
        for (var value : index) {
            ArrayElements.set(values, i++, DateTool.copyDates(value));
        }
        return values;
    }

    @Override
    public boolean selectObject(T obj) {
        return contains(obj);
    }

    @Override
    public String toString() {
        var sb = new StringBuilder();
        var f = false;
        for (Object o : index) {
            if (f) {
                sb.append(',');
            } else {
                f = true;
            }
            sb.append(o.toString());
        }
        return "[" + sb + "]";
    }

    @Override
    public boolean equals(Object o) {
        if (this == o)
            return true;
        return o instanceof EnumDomain<?> that && componentType.equals(that.componentType) && index.equals(that.index);
    }

    @Override
    public int hashCode() {
        var result = index.hashCode();
        result = 31 * result + componentType.hashCode();
        return result;
    }
}
