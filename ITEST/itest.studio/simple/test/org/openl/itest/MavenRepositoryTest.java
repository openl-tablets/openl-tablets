package org.openl.itest;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.tools.ToolProvider;

import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.SimpleFileServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.FileSystemUtils;

import org.openl.itest.core.JettyServer;

/**
 * OpenL Studio downloads the libraries that a project declares from a Maven repository.
 *
 * <p>The repository is a folder with the layout of a Maven repository. An HTTP server serves its files, as Nexus and
 * Artifactory do.
 *
 * <p>The test compiles the libraries of the repository. OpenL Studio can get their classes only through a download.
 */
class MavenRepositoryTest {

    private static final Path FIXTURE = Path.of("test-resources", "maven-repository");

    @TempDir
    Path temp;

    @Test
    void downloadsTheLibrariesOfAProject() throws Exception {
        var repository = Files.createDirectory(temp.resolve("remote"));
        publish(repository, "com.example", "rating-api");
        publish(repository, "org.openl.rules", "itest-module-studio-lacks");
        var projects = temp.resolve("projects");
        FileSystemUtils.copyRecursively(FIXTURE.resolve("project"), projects.resolve("declared"));
        FileSystemUtils.copyRecursively(FIXTURE.resolve("project"), projects.resolve("undeclared"));
        Files.delete(projects.resolve("undeclared/pom.xml"));

        var server = serve(repository);
        try (var client = JettyServer.get()
                .withInitParam("maven.repository.url", "http://localhost:" + server.getAddress().getPort())
                .withInitParam("maven.repository.local", temp.resolve("local").toString())
                .withInitParam("repository.design-file.uri", projects.toString())
                .start()) {
            client.test("test-resources-maven");
        } finally {
            server.stop(0);
        }
    }

    private static HttpServer serve(Path repository) {
        var server = SimpleFileServer.createFileServer(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0),
                repository.toAbsolutePath(),
                SimpleFileServer.OutputLevel.NONE);
        server.start();
        return server;
    }

    /** Compiles a library of the fixture and puts its jar and its POM into the repository. */
    private void publish(Path repository, String groupId, String artifactId) throws IOException {
        var classes = temp.resolve("classes").resolve(artifactId);
        var webapp = Path.of(System.getProperty("webservice-webapp"));
        try (var sources = Files.walk(FIXTURE.resolve("libraries").resolve(artifactId));
             var shipped = Files.list(webapp.resolve("WEB-INF/lib"))) {
            var classpath = shipped.map(Path::toString).collect(Collectors.joining(File.pathSeparator));
            var arguments = Stream.concat(Stream.of("-proc:none", "-d", classes.toString(), "-cp", classpath),
                    sources.filter(Files::isRegularFile).map(Path::toString)).toArray(String[]::new);
            assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, arguments));
        }
        var folder = repository.resolve(groupId.replace('.', '/')).resolve(artifactId).resolve("1.0.0");
        Files.createDirectories(folder);
        try (var jar = FileSystems.newFileSystem(folder.resolve(artifactId + "-1.0.0.jar"), Map.of("create", "true"))) {
            FileSystemUtils.copyRecursively(classes, jar.getPath("/"));
        }
        Files.writeString(folder.resolve(artifactId + "-1.0.0.pom"), """
                <project>
                    <modelVersion>4.0.0</modelVersion>
                    <groupId>%s</groupId>
                    <artifactId>%s</artifactId>
                    <version>1.0.0</version>
                </project>
                """.formatted(groupId, artifactId));
    }
}
