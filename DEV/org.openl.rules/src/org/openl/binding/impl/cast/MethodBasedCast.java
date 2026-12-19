package org.openl.binding.impl.cast;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import org.openl.binding.impl.method.AOpenMethodDelegator;
import org.openl.types.IMethodCaller;
import org.openl.types.IOpenClass;
import org.openl.types.impl.MethodCaller;
import org.openl.types.java.JavaOpenMethod;

@RequiredArgsConstructor
final class MethodBasedCast implements IOpenCast {

    private final IMethodCaller caller;
    @Getter
    private final boolean implicit;
    @Getter
    private final int distance;
    private final IOpenClass destType;
    private final Object nullObject;

    /** Whether the conversion is a Java method of the given library. */
    boolean isDeclaredIn(Class<?> library) {
        var method = AOpenMethodDelegator.unwrap(caller.getMethod());
        return method instanceof JavaOpenMethod javaMethod
                && javaMethod.getJavaMethod().getDeclaringClass() == library;
    }

    @Override
    public Object convert(Object from) {
        if (from == null) {
            // WARNING:
            // do not use this.nullObject as a result
            // it's just temp result for CastOperators.autocast() methods
            // to avoid ambiguous method call and choose a right methods
            return destType.nullObject();
        }
        var plain = caller instanceof JavaOpenMethod || caller.getClass() == MethodCaller.class;
        if (plain && caller.getMethod() instanceof JavaOpenMethod java && java.isStaticOfTwo()) {
            // a conversion runs for every converted argument: its two arguments go without an array
            return java.invokeStatic(from, nullObject);
        }
        Object[] params = {from, nullObject};
        return caller.invoke(null, params, null);
    }

}
