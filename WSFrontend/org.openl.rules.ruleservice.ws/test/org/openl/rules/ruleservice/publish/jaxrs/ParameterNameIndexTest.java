package org.openl.rules.ruleservice.publish.jaxrs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;

import org.junit.jupiter.api.Test;

import org.openl.classloader.OpenLClassLoader;

/**
 * A parameter without a JAX-RS annotation is named after its place, {@code arg2} for the third one. When that name
 * and the indexed one after it are both taken by the annotated parameters, the next free index is used.
 *
 * @author Yury Molchan
 */
class ParameterNameIndexTest {

    @SuppressWarnings("unused")
    public interface Service {
        @GET
        String byPath(@PathParam("arg2") String first, @PathParam("arg21") String second, String third);

        @GET
        @Path("/byQuery")
        String byQuery(@QueryParam("arg2") String first, @QueryParam("arg21") String second, String third);
    }

    @Test
    void aTakenNameAndIndexGiveTheNextIndex() {
        var enhanced = assertTimeoutPreemptively(Duration.ofSeconds(30), () -> {
            try (var classLoader = new OpenLClassLoader(getClass().getClassLoader())) {
                return JAXRSOpenLServiceEnhancerHelper.enhanceInterface(Service.class,
                        new Object(),
                        classLoader,
                        null,
                        false);
            }
        });

        var byPath = method(enhanced, "byPath");
        assertEquals("/byPath/{arg2: .*}/{arg21: .*}/{arg22: .*}", byPath.getAnnotation(Path.class).value());
        assertEquals("arg22", byPath.getParameters()[2].getAnnotation(PathParam.class).value());

        var byQuery = method(enhanced, "byQuery");
        assertEquals("arg22", byQuery.getParameters()[2].getAnnotation(QueryParam.class).value());
    }

    private static java.lang.reflect.Method method(Class<?> enhanced, String name) {
        try {
            return enhanced.getMethod(name, String.class, String.class, String.class);
        } catch (NoSuchMethodException e) {
            throw new AssertionError(e);
        }
    }
}
