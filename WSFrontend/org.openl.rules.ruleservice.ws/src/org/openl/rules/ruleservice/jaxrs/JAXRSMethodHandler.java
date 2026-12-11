package org.openl.rules.ruleservice.jaxrs;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.lang.reflect.UndeclaredThrowableException;
import java.util.Map;
import java.util.Objects;
import jakarta.ws.rs.core.Response;

import lombok.Getter;

import org.openl.rules.ruleservice.publish.jaxrs.JAXRSOpenLServiceEnhancerHelper;
import org.openl.runtime.AbstractOpenLMethodHandler;

class JAXRSMethodHandler extends AbstractOpenLMethodHandler<Method, Method> {

    @Getter
    private final Object target;
    private final Map<Method, Method> methodMap;

    @Override
    public Method getTargetMember(Method key) {
        return methodMap.get(key);
    }

    public JAXRSMethodHandler(Object target, Map<Method, Method> methodMap) {
        this.target = Objects.requireNonNull(target, "target cannot be null");
        this.methodMap = Objects.requireNonNull(methodMap, "methodMap cannot be null");
    }

    @Override
    public Object invoke(Method method, Object[] args) throws Exception {
        var m = methodMap.get(method);
        if (m == null) {
            throw new IllegalStateException("Method is not found in the map of methods.");
        }
        if (args != null && args.length > 0 && method.getParameterCount() != m.getParameterCount()) {
            args = unwrapRequestArgs(method, m, args);
        }

        Object o;

        try {
            o = m.invoke(target, args);
        } catch (InvocationTargetException | UndeclaredThrowableException e) {
            var ex = e.getCause();
            throw ex instanceof Exception e1 ? e1 : e;
        }

        if (o instanceof Response) {
            return o;
        }
        return Response.status(o == null ? Response.Status.NO_CONTENT : Response.Status.OK).entity(o).build();
    }

    /**
     * Replaces the request wrapper, the first argument, with the values it wraps. The arguments that are not wrapped
     * keep their order.
     *
     * <p>A request without a body wraps the values of an empty object: {@code null}, and zero or {@code false} for a
     * primitive.
     */
    private static Object[] unwrapRequestArgs(Method method, Method m, Object[] args)
            throws ReflectiveOperationException {
        var requestObject = args[0] != null ? args[0] : method.getParameterTypes()[0].getConstructor().newInstance();
        Object[] newArgs = new Object[m.getParameterCount()];
        var requestWrapperArgs = (Object[]) requestObject.getClass().getMethod("_args").invoke(requestObject);
        var i = 0;
        var j = 1;
        var k = 0;
        for (Parameter parameter : m.getParameters()) {
            if (JAXRSOpenLServiceEnhancerHelper.isParameterInWrapperClass(parameter)) {
                newArgs[i] = requestWrapperArgs[k++];
            } else {
                newArgs[i] = args[j++];
            }
            i++;
        }
        return newArgs;
    }
}
