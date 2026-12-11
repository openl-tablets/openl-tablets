package org.openl.rules.ruleservice.publish.jaxrs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.lang.reflect.Method;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;

import org.junit.jupiter.api.Test;

import org.openl.classloader.OpenLClassLoader;

/**
 * A parameter the server injects, annotated with {@link Context}, is neither a path nor a query parameter of a GET
 * operation.
 *
 * @author Yury Molchan
 */
class ContextParameterTest {

    @SuppressWarnings("unused")
    public interface Service {
        @GET
        String byPath(@Context HttpServletRequest request, int amount);

        @GET
        @Path("/byQuery")
        String byQuery(@Context HttpServletRequest request, int amount);
    }

    @Test
    void anInjectedParameterIsNoRequestValue() throws Exception {
        Class<?> enhanced;
        try (var classLoader = new OpenLClassLoader(getClass().getClassLoader())) {
            enhanced = JAXRSOpenLServiceEnhancerHelper.enhanceInterface(Service.class,
                    new Object(),
                    classLoader,
                    null,
                    false);
        }

        var byPath = method(enhanced, "byPath");
        assertEquals("/byPath/{arg1: .*}", byPath.getAnnotation(Path.class).value());
        assertFalse(byPath.getParameters()[0].isAnnotationPresent(PathParam.class));
        assertEquals("arg1", byPath.getParameters()[1].getAnnotation(PathParam.class).value());

        var byQuery = method(enhanced, "byQuery");
        assertFalse(byQuery.getParameters()[0].isAnnotationPresent(QueryParam.class));
        assertEquals("arg1", byQuery.getParameters()[1].getAnnotation(QueryParam.class).value());
    }

    private static Method method(Class<?> enhanced, String name) throws NoSuchMethodException {
        return enhanced.getMethod(name, HttpServletRequest.class, int.class);
    }
}
