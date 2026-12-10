package org.openl.rules.convertor;

import lombok.AccessLevel;
import lombok.Getter;

import org.openl.binding.ICastFactory;
import org.openl.binding.impl.cast.CastFactory;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.types.IOpenClass;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.ClassUtils;

public class ObjectToDataOpenCastConvertor {

    /** Created at the first conversion and shared by the concurrent calls of the rules. */
    @Getter(value = AccessLevel.PRIVATE, lazy = true)
    private final ICastFactory castFactory = CastFactory.create();

    public IOpenCast getConvertor(Class<?> fromClass, Class<?> toClass) {
        return getCastFactory().getCast(JavaOpenClass.getOpenClass(fromClass), JavaOpenClass.getOpenClass(toClass));
    }

    public Object convert(Object from, IOpenClass toClass) {
        if (from == null) {
            return toClass.nullObject();
        }
        var fromClass = from.getClass();
        if (ClassUtils.isAssignable(fromClass, toClass.getInstanceClass())) {
            return from;
        }
        var cast = getCastFactory().getCast(JavaOpenClass.getOpenClass(fromClass), toClass);

        if (cast != null) {
            return cast.convert(from);
        }

        throw new ClassCastException("Cannot convert " + fromClass + " to " + toClass);
    }
}
