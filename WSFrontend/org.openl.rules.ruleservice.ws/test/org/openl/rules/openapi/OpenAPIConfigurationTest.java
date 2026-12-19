package org.openl.rules.openapi;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.Set;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.core.util.Yaml;
import org.junit.jupiter.api.Test;

/**
 * The OpenAPI schema of a service, generated while the service is deployed.
 *
 * @author Yury Molchan
 */
class OpenAPIConfigurationTest {

    @Test
    void writesThePropertiesInAlphabeticalOrder() throws Exception {
        OpenAPIConfiguration.configure();
        var unsorted = new Unsorted("z", "a");

        assertAlphabetical(Json.mapper().writeValueAsString(unsorted));
        assertAlphabetical(Yaml.mapper().writeValueAsString(unsorted));
    }

    private static void assertAlphabetical(String written) {
        assertTrue(written.indexOf("alpha") < written.indexOf("zeta"), written);
    }

    public record Unsorted(String zeta, String alpha) {
    }

    @Test
    void letsTheClassLoaderOfAServiceGo() throws Exception {
        var queue = new ReferenceQueue<ClassLoader>();
        var released = generateInThrowawayClassLoader(queue);
        Reference<?> cleared = null;
        for (var i = 0; i < 100 && cleared == null; i++) {
            System.gc();
            cleared = queue.remove(10);
        }
        assertNull(released.get(), "The OpenAPI schema of a service keeps its class loader in memory.");
    }

    private static WeakReference<ClassLoader> generateInThrowawayClassLoader(ReferenceQueue<ClassLoader> queue)
            throws Exception {
        var classLoader = new CopyingClassLoader(Set.of(OpenAPIConfigurationTest.class.getName(),
                Service.class.getName(),
                Person.class.getName()));

        var openAPI = OpenAPIConfiguration.generateOpenAPI(classLoader.loadClass(Service.class.getName()),
                new ObjectMapper());

        assertNotNull(openAPI.getComponents().getSchemas().get("Person"), openAPI.toString());
        return new WeakReference<>(classLoader, queue);
    }

    @Path("/")
    public interface Service {
        @POST
        @Path("/greet")
        Person greet(Person person);
    }

    public static class Person {
        private String name;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }

    /** Defines classes of its own from the bytes of other ones, as the class loader of a service does. */
    private static final class CopyingClassLoader extends ClassLoader {

        private final Set<String> copied;

        CopyingClassLoader(Set<String> copied) {
            super(CopyingClassLoader.class.getClassLoader());
            this.copied = copied;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!copied.contains(name)) {
                return super.loadClass(name, resolve);
            }
            synchronized (getClassLoadingLock(name)) {
                var loaded = findLoadedClass(name);
                if (loaded != null) {
                    return loaded;
                }
                try (var in = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                    var bytes = in.readAllBytes();
                    return defineClass(name, bytes, 0, bytes.length);
                } catch (IOException e) {
                    throw new ClassNotFoundException(name, e);
                }
            }
        }
    }
}
