package org.openl.rules.ruleservice.jaxrs;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.UndeclaredThrowableException;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import jakarta.ws.rs.core.Response;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;

import org.openl.rules.ruleservice.publish.jaxrs.JAXRSOpenLServiceEnhancerHelper;
import org.openl.runtime.AbstractOpenLMethodHandler;

class JAXRSMethodHandler extends AbstractOpenLMethodHandler<Method, Method> {

    @Getter
    private final Object target;
    private final Map<Method, Method> methodMap;
    private final Map<Method, RequestWrapper> requestWrappers = new ConcurrentHashMap<>();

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
            args = requestWrappers.computeIfAbsent(method, key -> RequestWrapper.of(key, m)).unwrap(args);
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
     * How the request wrapper of a service method is unwrapped. It is read once for the method: the annotations of a
     * parameter are costly to ask on every request.
     */
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class RequestWrapper {
        /** The class of the request wrapper, the first argument of the service method. */
        private final Class<?> wrapperType;
        /** The method of the wrapper that gives the values it wraps. */
        private final Method values;
        /** For each parameter of the rule method, whether its value comes from the wrapper. */
        private final boolean[] wrapped;

        @SneakyThrows(NoSuchMethodException.class)
        static RequestWrapper of(Method method, Method m) {
            var wrapperType = method.getParameterTypes()[0];
            var parameters = m.getParameters();
            var wrapped = new boolean[parameters.length];
            for (var i = 0; i < parameters.length; i++) {
                wrapped[i] = JAXRSOpenLServiceEnhancerHelper.isParameterInWrapperClass(parameters[i]);
            }
            return new RequestWrapper(wrapperType, wrapperType.getMethod("_args"), wrapped);
        }

        /**
         * Replaces the request wrapper, the first argument, with the values it wraps. The arguments that are not
         * wrapped keep their order.
         *
         * <p>A request without a body wraps the values of an empty object: {@code null}, and zero or {@code false}
         * for a primitive.
         */
        Object[] unwrap(Object[] args) throws ReflectiveOperationException {
            var requestObject = args[0] != null ? args[0] : wrapperType.getConstructor().newInstance();
            var requestWrapperArgs = (Object[]) values.invoke(requestObject);
            var newArgs = new Object[wrapped.length];
            var j = 1;
            var k = 0;
            for (var i = 0; i < wrapped.length; i++) {
                newArgs[i] = wrapped[i] ? requestWrapperArgs[k++] : args[j++];
            }
            return newArgs;
        }
    }
}
