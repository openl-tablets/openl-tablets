package org.openl.binding.impl.cast;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * The implicit casts which keep the value as it is. They differ in the distance only.
 */
@Getter
@RequiredArgsConstructor
public enum JavaIdentityCast implements IOpenCast {

    NO_CAST(CastFactory.NO_CAST_DISTANCE),
    UP(CastFactory.JAVA_UP_CAST_DISTANCE),
    UP_ARRAY(CastFactory.JAVA_UP_ARRAY_TO_ARRAY_CAST_DISTANCE),
    /** Emulates type boxing. */
    BOXING(CastFactory.JAVA_BOXING_CAST_DISTANCE),
    /** Emulates type boxing followed by an up cast. */
    BOXING_UP(CastFactory.JAVA_BOXING_UP_CAST_DISTANCE);

    private final int distance;

    @Override
    public Object convert(Object from) {
        return from;
    }

    @Override
    public boolean isImplicit() {
        return true;
    }
}
