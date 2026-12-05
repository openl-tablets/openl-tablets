package org.openl.binding.impl.cast;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import org.openl.types.IMethodCaller;
import org.openl.types.IOpenClass;

@RequiredArgsConstructor
final class MethodBasedCast implements IOpenCast {

    private final IMethodCaller caller;
    @Getter
    private final boolean implicit;
    @Getter
    private final int distance;
    private final IOpenClass destType;
    private final Object nullObject;

    @Override
    public Object convert(Object from) {
        if (from == null) {
            // WARNING:
            // do not use this.nullObject as a result
            // it's just temp result for CastOperators.autocast() methods
            // to avoid ambiguous method call and choose a right methods
            return destType.nullObject();
        }
        Object[] params = {from, nullObject};
        return caller.invoke(null, params, null);
    }

}
