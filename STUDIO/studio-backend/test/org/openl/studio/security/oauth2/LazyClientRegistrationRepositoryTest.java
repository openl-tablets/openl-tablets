package org.openl.studio.security.oauth2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;

/**
 * Reads the client registration from the authorization server only when it is first asked for, keeps it once read,
 * and asks again after a failed read.
 */
class LazyClientRegistrationRepositoryTest {

    private static final String DISCOVERY = "/.well-known/openid-configuration";

    private final AtomicBoolean available = new AtomicBoolean(true);
    private final AtomicInteger discoveries = new AtomicInteger();
    private HttpServer server;
    private String issuer;
    private LazyClientRegistrationRepository repository;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", this::answer);
        server.start();
        issuer = "http://localhost:" + server.getAddress().getPort() + "/realm";
        var environment = new MockEnvironment().withProperty("security.oauth2.issuer-uri", issuer)
                .withProperty("security.oauth2.client-id", "studio")
                .withProperty("security.oauth2.client-secret", "secret")
                .withProperty("security.oauth2.scope", "openid,profile")
                .withProperty("security.oauth2.grant-type", "authorization_code");
        repository = new LazyClientRegistrationRepository(environment);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    private void answer(HttpExchange exchange) throws IOException {
        try (exchange) {
            if (!available.get() || !exchange.getRequestURI().getPath().equals("/realm" + DISCOVERY)) {
                exchange.sendResponseHeaders(503, -1);
                return;
            }
            discoveries.incrementAndGet();
            var body = """
                    {"issuer": "%1$s",
                     "authorization_endpoint": "%1$s/auth",
                     "token_endpoint": "%1$s/token",
                     "userinfo_endpoint": "%1$s/userinfo",
                     "jwks_uri": "%1$s/certs",
                     "response_types_supported": ["code"],
                     "subject_types_supported": ["public"],
                     "id_token_signing_alg_values_supported": ["RS256"]}
                    """.formatted(issuer).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        }
    }

    @Test
    void readsTheRegistrationOfStudioFromTheAuthorizationServer() {
        var registration = repository.findByRegistrationId("webstudio");

        assertNotNull(registration);
        assertEquals("studio", registration.getClientId());
        assertEquals("secret", registration.getClientSecret());
        assertEquals(Set.of("openid", "profile"), registration.getScopes());
        assertEquals(AuthorizationGrantType.AUTHORIZATION_CODE, registration.getAuthorizationGrantType());
        assertEquals(issuer + "/token", registration.getProviderDetails().getTokenUri());
        assertNull(repository.findByRegistrationId("other"));
        assertEquals(1, discoveries.get());
    }

    @Test
    void asksTheAuthorizationServerAgainAfterAFailedRead() {
        available.set(false);

        assertNull(repository.findByRegistrationId("webstudio"));

        available.set(true);
        assertNotNull(repository.findByRegistrationId("webstudio"));
        assertNotNull(repository.findByRegistrationId("webstudio"));
        assertEquals(1, discoveries.get());
    }

    @Test
    void readsTheAuthorizationServerOnceForConcurrentFirstRequests() throws Exception {
        var threads = 8;
        var start = new CountDownLatch(1);
        var calls = new ArrayList<Callable<ClientRegistration>>();
        for (var i = 0; i < threads; i++) {
            calls.add(() -> {
                start.await();
                return repository.findByRegistrationId("webstudio");
            });
        }
        try (var executor = Executors.newFixedThreadPool(threads)) {
            var results = calls.stream().map(executor::submit).toList();
            start.countDown();
            for (Future<ClientRegistration> result : results) {
                assertNotNull(result.get());
            }
        }

        assertEquals(1, discoveries.get());
    }
}
