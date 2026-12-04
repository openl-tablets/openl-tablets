package org.openl.rules.dt.element;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import org.openl.binding.impl.cast.IOpenCast;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public final class ConditionCasts {
    private final IOpenCast castToInputType;
    @Getter
    private final IOpenCast castToConditionType;

    public boolean atLeastOneExists() {
        return castToInputType != null || castToConditionType != null;
    }

    public boolean isCastToConditionTypeExists() {
        return castToConditionType != null;
    }

    public boolean isCastToInputTypeExists() {
        return castToInputType != null;
    }

    public Object castToInputType(Object value) {
        if (castToInputType != null) {
            return castToInputType.convert(value);
        }
        return value;
    }

    public Object castToConditionType(Object value) {
        if (castToConditionType != null) {
            return castToConditionType.convert(value);
        }
        return value;
    }
}
