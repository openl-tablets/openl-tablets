package org.openl.rules.maven;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.net.ConnectException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.eclipse.jetty.server.ServerConnector;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.zip.ZipRepositoryFactory;

/**
 * Covers how {@link AppServer} reads the readiness of the verified application: only the {@code READY} answer
 * passes, and an application that does not answer fails the check in time instead of blocking the build.
 * Covers also the repository settings the application is given the deployment by.
 *
 * @author Yury Molchan
 */
class AppServerTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    private final CountDownLatch release = new CountDownLatch(1);
    private HttpServer server;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/ready", exchange -> answer(exchange, 200, "READY"));
        server.createContext("/failed", exchange -> answer(exchange, 200, "FAILED"));
        server.createContext("/unavailable", exchange -> answer(exchange, 503, "READY"));
        server.createContext("/silent", exchange -> awaitRelease());
        server.start();
    }

    @AfterEach
    void stopServer() {
        release.countDown();
        server.stop(0);
    }

    @Test
    void passesWhenTheApplicationIsReady() {
        assertDoesNotThrow(() -> AppServer.checkReadiness(uri("/ready"), TIMEOUT));
    }

    @Test
    void failsWhenTheApplicationIsNotReady() {
        var error = assertThrows(IOException.class, () -> AppServer.checkReadiness(uri("/failed"), TIMEOUT));

        assertEquals("Server startup failure: FAILED", error.getMessage());
    }

    @Test
    void failsOnAnErrorStatusWhateverTheBodySays() {
        var error = assertThrows(IOException.class, () -> AppServer.checkReadiness(uri("/unavailable"), TIMEOUT));

        assertEquals("Server startup failure: HTTP status 503", error.getMessage());
    }

    @Test
    void failsInTimeWhenTheApplicationDoesNotAnswer() {
        assertTimeoutPreemptively(TIMEOUT,
                () -> assertThrows(SocketTimeoutException.class,
                        () -> AppServer.checkReadiness(uri("/silent"), Duration.ofMillis(200))));
    }

    @Test
    void theVerifiedApplicationListensOnTheLoopbackInterfaceOnly() throws Exception {
        var jetty = AppServer.newServer();
        jetty.start();
        try {
            var port = ((ServerConnector) jetty.getConnectors()[0]).getLocalPort();
            try (var socket = new Socket(InetAddress.getLoopbackAddress(), port)) {
                assertTrue(socket.isConnected());
            }
            // Another machine of the network reaches the build machine by an address of its own
            var external = externalAddress();
            assumeTrue(external != null, "The machine has no network address other than the loopback one");
            assertThrows(ConnectException.class, () -> new Socket(external, port).close());
        } finally {
            jetty.stop();
        }
    }

    private static @Nullable InetAddress externalAddress() throws IOException {
        return NetworkInterface.networkInterfaces()
                .filter(AppServerTest::isUp)
                .flatMap(NetworkInterface::inetAddresses)
                .filter(address -> address instanceof Inet4Address && !address.isLoopbackAddress())
                .findFirst()
                .orElse(null);
    }

    private static boolean isUp(NetworkInterface network) {
        try {
            return network.isUp() && !network.isLoopback();
        } catch (IOException e) {
            return false;
        }
    }

    private URI uri(String path) {
        var address = server.getAddress();
        return URI.create("http://" + address.getHostString() + ":" + address.getPort() + path);
    }

    private static void answer(HttpExchange exchange, int status, String body) throws IOException {
        var bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        try (var out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    /**
     * Keeps the request unanswered until the test is over.
     */
    private void awaitRelease() {
        try {
            release.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void servesADeploymentWhosePathHoldsAComma(@TempDir Path folder) throws Exception {
        var deployment = Files.createDirectories(folder.resolve("rules, v2")).resolve("pricing-1.0-deployment.zip");
        archive(deployment, "rules.xml");

        assertEquals(List.of("pricing-1.0-deployment/rules.xml"), served(deployment));
    }

    @Test
    void servesTheDeploymentNotAnArchiveOfItsNameInTheWorkingFolder(@TempDir Path folder) throws Exception {
        var name = "pricing-" + UUID.randomUUID() + ".zip";
        var deployment = folder.resolve(name);
        archive(deployment, "rules.xml");
        var stale = Path.of(name);
        archive(stale, "stale.xml");
        try {
            assertEquals(deployment.toAbsolutePath().toString(),
                    AppServer.repositorySettings(deployment.toString()).get("production-repository.archives"));
            assertEquals(List.of(name.replace(".zip", "/rules.xml")), served(deployment));
        } finally {
            Files.delete(stale);
        }
    }

    @Test
    void refusesADeploymentWithACommaInItsPathAndAnArchiveOfItsNameInTheWorkingFolder(@TempDir Path folder)
            throws Exception {
        var name = "pricing-" + UUID.randomUUID() + ".zip";
        var deployment = Files.createDirectories(folder.resolve("rules, v2")).resolve(name);
        archive(deployment, "rules.xml");
        var stale = Path.of(name);
        archive(stale, "stale.xml");
        var path = deployment.toString();
        try {
            var error = assertThrows(IllegalStateException.class, () -> AppServer.repositorySettings(path));

            assertEquals("Cannot verify '%s': the working folder holds '%s' too.".formatted(deployment, name),
                    error.getMessage());
        } finally {
            Files.delete(stale);
        }
    }

    private static void archive(Path file, String entry) throws IOException {
        try (var zip = new ZipOutputStream(Files.newOutputStream(file))) {
            zip.putNextEntry(new ZipEntry(entry));
            zip.write("<project/>".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }

    /** The files of the repository the verified application is given the deployment by. */
    private static List<String> served(Path deployment) throws Exception {
        var settings = AppServer.repositorySettings(deployment.toString());
        var repository = new ZipRepositoryFactory().create(key -> settings.get("production-repository." + key));
        try (repository) {
            return repository.list("").stream().map(FileData::getName).toList();
        }
    }
}
