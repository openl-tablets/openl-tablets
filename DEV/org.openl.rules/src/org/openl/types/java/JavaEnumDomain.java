package org.openl.types.java;

import java.util.Arrays;
import java.util.Iterator;
import java.util.Objects;

import lombok.Getter;

import org.openl.domain.IDomain;
import org.openl.util.CollectionUtils;

public class JavaEnumDomain implements IDomain<Object> {

    @Getter
    private final JavaOpenEnum enumClass;

    public JavaEnumDomain(JavaOpenEnum enumClass) {
        this.enumClass = Objects.requireNonNull(enumClass, "enumClass cannot be null");
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public Iterator iterator() {
        return Arrays.asList(enumClass.getInstanceClass().getEnumConstants()).iterator();
    }

    public int size() {
        return enumClass.getInstanceClass().getEnumConstants().length;
    }

    @Override
    public Object toArray(Class<?> componentType) {
        return CollectionUtils.toArray(Arrays.asList(enumClass.getInstanceClass().getEnumConstants()), componentType);
    }

    @Override
    public boolean selectObject(Object obj) {
        return enumClass.getInstanceClass().isInstance(obj);
    }

    public Object getValue(int index) {
        return enumClass.getInstanceClass().getEnumConstants()[index];
    }

    @Override
    public String toString() {
        return Arrays.toString(enumClass.getInstanceClass().getEnumConstants());
    }

    @Override
    public boolean equals(Object o) {
        if (this == o)
            return true;
        if (o == null || getClass() != o.getClass())
            return false;

        var objects = (JavaEnumDomain) o;

        return enumClass.equals(objects.enumClass);
    }

    @Override
    public int hashCode() {
        return enumClass.hashCode();
    }
}
