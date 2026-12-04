package org.openl.binding.impl;

import java.util.Collection;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import org.openl.binding.ICastFactory;
import org.openl.binding.impl.cast.CastFactory;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.types.IOpenClass;
import org.openl.types.NullOpenClass;
import org.openl.types.java.JavaOpenClass;

/**
 * Contains information needed to cast two types to wider type
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class CastToWiderType {
    @Getter
    private final IOpenClass widerType;

    /**
     * The cast from type1 to {@link #widerType}, or {@code null} when no cast is needed.
     */
    @Getter
    private final IOpenCast cast1;

    /**
     * The cast from type2 to {@link #widerType}, or {@code null} when no cast is needed.
     */
    @Getter
    private final IOpenCast cast2;

    /**
     * Find wider type for types type1 and type 2 and needed casts for them.
     *
     * @param castFactory binding context
     * @param type1       first type
     * @param type2       second type
     * @return cast information
     */
    public static CastToWiderType create(ICastFactory castFactory, IOpenClass type1, IOpenClass type2) {
        var widerType = castFactory.findClosestClass(type1, type2);
        var castToParent1 = castFactory.getCast(type1, widerType);
        var castToParent2 = castFactory.getCast(type2, widerType);
        return new CastToWiderType(widerType, castToParent1, castToParent2);
    }

    // Acknowledged debt (DEV/AGENTS.md): it waits for the support of generics in OpenL.
    @SuppressWarnings("java:S1135")
    public static IOpenClass defineCollectionWiderType(Collection<?> collection) {
        // TODO remove after adding a support of generics to OpenL
        if (collection == null) {
            return NullOpenClass.the;
        }
        var castFactory = CastFactory.create();
        IOpenClass widerType = null;
        for (Object ob : collection) {
            if (ob != null) {
                if (widerType == null) {
                    widerType = JavaOpenClass.getOpenClass(ob.getClass());
                    continue;
                }
                IOpenClass fieldType = JavaOpenClass.getOpenClass(ob.getClass());
                widerType = create(castFactory, widerType, fieldType).getWiderType();
            }
        }
        if (widerType == null) {
            return NullOpenClass.the;
        }
        return widerType;
    }
}
