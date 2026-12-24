package org.openl.rules.openapi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import com.sun.net.httpserver.HttpServer;
import io.swagger.parser.OpenAPIParser;
import io.swagger.v3.oas.models.OpenAPI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class OpenApiReferenceGuardTest {

    private static final String SCHEMA = """
            {"type": "object", "properties": {"street": {"type": "string"}}}""";

    @TempDir
    Path temp;

    private Path project;
    private HttpServer server;
    private final AtomicInteger requests = new AtomicInteger();

    @BeforeEach
    void setUp() throws IOException {
        project = Files.createDirectories(temp.resolve("project/api"));
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/Address.json", exchange -> {
            requests.incrementAndGet();
            var body = SCHEMA.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/Pet.json", exchange -> {
            var body = """
                    {"type": "object", "properties": {"address": {"$ref": "%s"}}}""".formatted(remote("localhost"))
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
        OpenApiReferenceGuard.setAllowedHosts(null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"3.0.1", "3.1.0"})
    void remoteReferenceIsNotRequestedByDefault(String version) throws IOException {
        var ref = remote("127.0.0.1");
        var file = openApi(version, ref);

        var refused = assertThrows(RefusedReferenceException.class, () -> read(file, project));

        assertEquals("The reference '" + ref + "' in 'openapi.json' is refused: the host '127.0.0.1' is not allowed. "
                + "To allow it, add the host to the 'openapi.ref.allowed.hosts' setting.", refused.getMessage());
        assertEquals(0, requests.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {"3.0.1", "3.1.0"})
    void remoteReferenceIsRequestedWhenItsHostIsAllowed(String version) throws IOException {
        OpenApiReferenceGuard.setAllowedHosts(" example.com , 127.0.0.1, not a host, [::1]");

        var openApi = read(openApi(version, remote("127.0.0.1")), null);

        assertEquals(1, requests.get());
        assertTrue(openApi.toString().contains("street"));
    }

    @Test
    void anotherHostThanTheAllowedOneIsRefused() throws IOException {
        OpenApiReferenceGuard.setAllowedHosts("example.com");
        var file = openApi("3.0.1", remote("LOCALHOST"));

        assertRefused(file, "the host 'LOCALHOST' is not allowed");
        assertEquals(0, requests.get());
    }

    @Test
    void fileOfAnAllowedHostLeadsToNoOtherHostInOpenApi31() throws IOException {
        OpenApiReferenceGuard.setAllowedHosts("127.0.0.1");

        var openApi = read(openApi("3.1.0", "http://127.0.0.1:" + port() + "/Pet.json"), project);

        assertEquals(0, requests.get());
        assertTrue(openApi.toString().contains("address"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"../../outside/Address.json", "..\\\\..\\\\outside\\\\Address.json",
            "%2e%2e/%2e%2e/outside/Address.json", "sub%2fdeep/../../../outside/Address.json", "/etc/passwd",
            "file:///etc/passwd", "classpath:openl-default.properties", "//example.com/Address.json",
            "http://exa mple.com/Address.json", "http:Address.json"})
    void referenceLeavingTheProjectIsRefused(String ref) throws IOException {
        OpenApiReferenceGuard.setAllowedHosts("example.com");
        Files.writeString(Files.createDirectories(temp.resolve("outside")).resolve("Address.json"), SCHEMA);
        var file = openApi("3.0.1", ref);

        assertRefused(file, "is refused");
    }

    @ParameterizedTest
    @ValueSource(strings = {"x#y/../../../outside/Address.json#/a", "#y/../../../outside/Address.json#/a"})
    void fragmentDoesNotHideAPath(String ref) throws IOException {
        Files.writeString(Files.createDirectories(temp.resolve("outside")).resolve("Address.json"), "{\"a\": %s}"
                .formatted(SCHEMA));
        var file = openApi("3.0.1", ref);

        assertRefused(file, "The reference '" + ref + "' in 'openapi.json' is refused: it leads to no file of the "
                + "project.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"a..b../Address.json#/a", "a$..b../Address.json#/a", "nosuch.json", "Address.json?v=1#/a",
            "Address.json#anchor"})
    void missingFileIsRefusedInOpenApi30(String ref) throws IOException {
        Files.writeString(project.resolve("Address.json"), SCHEMA);
        Files.writeString(temp.resolve("project/Address.json"), SCHEMA);
        var file = openApi("3.0.1", ref);
        var folder = temp.resolve("project");

        var refused = assertThrows(RefusedReferenceException.class, () -> read(file, folder));

        assertEquals("The reference '" + ref + "' in 'openapi.json' is refused: it leads to no file of the project.",
                refused.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"%252e%252e/Address.json#/a", "%2e%2e/Address.json", "x%23/../Address.json#/a",
            "sub/%2e%2e/Address.json"})
    void encodedPathIsRefusedInOpenApi31(String ref) throws IOException {
        Files.writeString(project.resolve("Address.json"), SCHEMA);
        Files.writeString(temp.resolve("project/Address.json"), SCHEMA);
        var file = openApi("3.1.0", ref);
        var folder = temp.resolve("project");

        var refused = assertThrows(RefusedReferenceException.class, () -> read(file, folder));

        assertEquals("The reference '" + ref + "' in 'openapi.json' is refused: it leads to no file of the project.",
                refused.getMessage());
    }

    @Test
    void encodedIdentifierOfASchemaIsRefusedInOpenApi31() throws IOException {
        Files.writeString(project.resolve("Address.json"), SCHEMA);
        var file = project.resolve("openapi.json");
        Files.writeString(file, """
                {"openapi": "3.1.0", "info": {"title": "t", "version": "1"}, "paths": {}, "components": {"schemas":
                {"Pet": {"$id": "%252e%252e/", "type": "object", "properties": {"address": {"$ref": "Address.json"}}}}}}
                """);

        assertRefused(file, "The reference '%252e%252e/' in 'openapi.json' is refused: it leads to no file of the "
                + "project.");
    }

    @Test
    void nameLikeReferenceOfAProjectFileIsRefused() throws IOException {
        Files.writeString(Files.createDirectories(project.resolve("a$..b..")).resolve("Address.json"), SCHEMA);
        Files.writeString(project.resolve("common.json"), """
                {"Pet": {"type": "object", "properties": {"address": {"$ref": "a$..b../Address.json"}}}}""");

        assertRefused(openApi("3.0.1", "common.json#/Pet"), "The reference 'a$..b../Address.json' in 'common.json' "
                + "is refused: it leads to no file of the project.");

        var file = Files.writeString(project.resolve("openapi.yaml"), """
                openapi: 3.0.1
                info: {title: t, version: '1'}
                paths: {}
                components:
                  schemas:
                    Pet:
                      type: object
                      discriminator:
                        propertyName: kind
                        mapping:
                          cat: a$..b../Address.json
                """);
        assertRefused(file, "The reference 'a$..b../Address.json' in 'openapi.yaml' is refused: it leads to no file "
                + "of the project.");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"3.0.1|common.json#/Pet", "3.1.0|common.json#/Pet",
            "3.0.1|./common.json#/Pet", "3.1.0|./common.json#/Pet", "3.0.1|sub/../common.json#/Pet",
            "3.1.0|sub/../common.json#/Pet", "3.0.1|Address.json", "3.1.0|Address.json",
            "3.0.1|common.json#/Owner", "3.1.0|common.json#/Owner", "3.0.1|50%off.json#/Pet",
            "3.0.1|a$b.json#/Pet", "3.1.0|a$b.json#/Pet", "3.1.0|common.json#pet", "3.1.0|common.json?v=1#/Pet"})
    void legitimateReferencesAreRead(String version, String ref) throws IOException {
        var common = """
                {"Pet": {"$anchor": "pet", "type": "object", "properties": {"street": {"type": "string"}}},
                "Owner": {"type": "object", "properties": {"pet": {"$ref": "#/Pet"},
                "address": {"$ref": "Address.json"}}}}""";
        Files.createDirectories(project.resolve("sub"));
        Files.writeString(project.resolve("Address.json"), SCHEMA);
        for (var name : new String[] {"common.json", "50%off.json", "a$b.json"}) {
            Files.writeString(project.resolve(name), common);
        }

        var openApi = read(openApi(version, ref), project);

        assertTrue(openApi.toString().contains("street"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"3.0.1|#/components/schemas/Pet", "3.1.0|#/components/schemas/Pet",
            "3.0.1|Pet"})
    void referenceInsideTheDocumentIsNotLimited(String version, String ref) throws IOException {
        var file = Files.writeString(project.resolve("openapi.json"), """
                {"openapi": "%s", "info": {"title": "t", "version": "1"}, "paths": {}, "components": {"schemas":
                {"Pet": %s, "Owner": {"type": "object", "properties": {"pet": {"$ref": "%s"}}}}}}"""
                .formatted(version, SCHEMA, ref));

        assertNotNull(read(file, null).getComponents().getSchemas().get("Owner"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"3.0.1", "3.1.0"})
    void fileOfTheProjectIsRead(String version) throws IOException {
        Files.writeString(Files.createDirectories(temp.resolve("project/common")).resolve("Address.json"), SCHEMA);

        var openApi = read(openApi(version, "../common/Address.json"), temp.resolve("project"));

        assertTrue(openApi.toString().contains("street"));
    }

    @Test
    void pathWithASpaceIsAPath() throws IOException {
        Files.writeString(Files.createDirectories(project.resolve("common types")).resolve("Address.json"), SCHEMA);

        var openApi = read(openApi("3.0.1", "common types/Address.json"), project);

        assertTrue(openApi.toString().contains("street"));
    }

    @Test
    void fileThatStandsAloneRefersToNoOtherFile() throws IOException {
        Files.writeString(project.resolve("Address.json"), SCHEMA);
        var file = openApi("3.0.1", "Address.json");

        var refused = assertThrows(RefusedReferenceException.class, () -> read(file, null));

        assertEquals("The reference 'Address.json' in 'openapi.json' is refused: it leads outside the project.",
                refused.getMessage());
    }

    @Test
    void referencesOfAFileOfTheProjectAreChecked() throws IOException {
        Files.writeString(project.resolve("Address.json"), """
                {"type": "object", "properties": {"country": {"$ref": "%s"}, "self": {"$ref": "Address.json"}}}"""
                .formatted(remote("127.0.0.1")));
        var file = openApi("3.0.1", "./Address.json");

        assertRefused(file, "in 'Address.json' is refused: the host '127.0.0.1' is not allowed");
        assertEquals(0, requests.get());
    }

    @Test
    void discriminatorMappingIsCheckedAsAReference() throws IOException {
        var file = project.resolve("openapi.yaml");
        var document = """
                openapi: 3.0.1
                info: {title: t, version: '1'}
                paths: {}
                components:
                  schemas:
                    Dog: {type: object}
                    Pet:
                      type: object
                      properties:
                        mapping: {type: string}
                      discriminator:
                        propertyName: kind
                        mapping:
                          dog: Dog
                          cat: %s
                """;
        Files.writeString(file, document.formatted("'#/components/schemas/Dog'"));
        assertNotNull(read(file, project).getComponents().getSchemas().get("Pet"));

        Files.writeString(file, document.formatted(remote("127.0.0.1")));
        assertRefused(file, "the host '127.0.0.1' is not allowed");
        assertEquals(0, requests.get());
    }

    @Test
    void propertyNamedMappingIsNotAReference() throws IOException {
        var file = Files.writeString(project.resolve("openapi.yaml"), """
                openapi: 3.0.1
                info: {title: t, version: '1'}
                paths: {}
                components:
                  schemas:
                    Rate:
                      type: object
                      properties:
                        mapping:
                          type: string
                          description: See ../rates.md for the codes.
                          example: codes/rates
                """);

        assertNotNull(read(file, null).getComponents().getSchemas().get("Rate"));
    }

    @Test
    void referenceInAPropertyNamedExampleIsChecked() throws IOException {
        var document = """
                {"openapi": "3.0.1", "info": {"title": "t", "version": "1"}, "paths": {}, "components": {"schemas":
                {"Pet": {"type": "object", %s}}}}""";
        var ref = "{\"$ref\": \"%s\"}".formatted(remote("127.0.0.1"));
        var file = project.resolve("openapi.json");

        Files.writeString(file, document.formatted("\"properties\": {\"example\": " + ref + "}"));
        assertRefused(file, "the host '127.0.0.1' is not allowed");

        // A value of an example is not told from a schema: a "$ref" key in it is checked as well.
        Files.writeString(file, document.formatted("\"example\": " + ref));
        assertRefused(file, "the host '127.0.0.1' is not allowed");
        assertEquals(0, requests.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {"file:///etc/", "../../", "http://127.0.0.1/schemas/", "urn:a b"})
    void identifierOfASchemaDoesNotMoveAReferenceOutOfTheProject(String id) throws IOException {
        Files.writeString(project.resolve("passwd"), SCHEMA);
        var file = project.resolve("openapi.json");
        Files.writeString(file, """
                {"openapi": "3.1.0", "info": {"title": "t", "version": "1"}, "paths": {}, "components": {"schemas":
                {"Pet": {"$id": "%s", "type": "object", "properties": {"address": {"$ref": "passwd"}}}}}}"""
                .formatted(id));

        assertRefused(file, "is refused");
    }

    @Test
    void identifierOfASchemaInsideTheProjectIsFollowed() throws IOException {
        Files.writeString(Files.createDirectories(project.resolve("schemas")).resolve("Address.json"), SCHEMA);
        var file = project.resolve("openapi.json");
        Files.writeString(file, """
                {"openapi": "3.1.0", "info": {"title": "t", "version": "1"}, "paths": {}, "components": {"schemas":
                {"Pet": {"$id": "schemas/", "type": "object", "properties": {"address": {"$ref": "Address.json"}}}}}}
                """);
        Files.writeString(project.resolve("Address.json"), SCHEMA);

        assertNotNull(read(file, project).getComponents().getSchemas().get("Pet"));
    }

    @Test
    void identifierOfASchemaIsFollowedInAFolderWithASpace() throws IOException {
        var folder = Files.createDirectories(temp.resolve("my project/api"));
        Files.writeString(Files.createDirectories(folder.resolve("schemas")).resolve("Address.json"), SCHEMA);
        Files.writeString(folder.resolve("Address.json"), SCHEMA);
        var file = Files.writeString(folder.resolve("openapi.json"), """
                {"openapi": "3.1.0", "info": {"title": "t", "version": "1"}, "paths": {}, "components": {"schemas":
                {"Pet": {"$id": "schemas/", "type": "object", "properties": {"address": {"$ref": "Address.json"}}}}}}
                """);

        assertNotNull(read(file, folder).getComponents().getSchemas().get("Pet"));
    }

    @Test
    void fileInAnArchiveIsChecked() throws IOException {
        var archive = temp.resolve("project.zip");
        try (var zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            zip.putNextEntry(new ZipEntry("openapi.json"));
            zip.write(Files.readAllBytes(openApi("3.0.1", remote("127.0.0.1"))));
            zip.closeEntry();
        }
        var location = "jar:" + archive.toUri() + "!/openapi.json";

        var refused = assertThrows(RefusedReferenceException.class,
                () -> OpenApiReferenceGuard.parseOptions(location, project));

        assertTrue(refused.getMessage().contains("the host '127.0.0.1' is not allowed"), refused.getMessage());
    }

    @Test
    void fileInAnArchiveRefersToNoOtherFile() throws IOException {
        var archive = temp.resolve("project.zip");
        try (var zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            zip.putNextEntry(new ZipEntry("openapi.json"));
            zip.write(Files.readAllBytes(openApi("3.0.1", "Address.json")));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("Address.json"));
            zip.write(SCHEMA.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        var location = "jar:" + archive.toUri() + "!/openapi.json";

        var refused = assertThrows(RefusedReferenceException.class,
                () -> OpenApiReferenceGuard.parseOptions(location, project));

        assertEquals("The reference 'Address.json' in 'openapi.json' is refused: a file in an archive refers to no "
                + "other file.", refused.getMessage());
    }

    @Test
    void archiveAtARemoteAddressIsNeverRead() {
        for (var location : List.of("jar:http://127.0.0.1:1/project.zip!/openapi.json",
                "JAR:https://example.com/project.zip!/openapi.json",
                "jar:ftp://example.com/project.zip!/openapi.json")) {
            var refused = assertThrows(RefusedReferenceException.class,
                    () -> OpenApiReferenceGuard.parseOptions(location, project));

            assertEquals("The OpenAPI file '" + location + "' is refused: its archive is no local file.",
                    refused.getMessage());
        }
    }

    @Test
    void fileThatCannotBeReadIsLeftToTheParser() {
        assertTrue(OpenApiReferenceGuard.parseOptions("no/such/openapi.json", project).isResolve());
        assertTrue(OpenApiReferenceGuard.parseOptions("jar:file:/no/such.zip!/openapi.json", project).isResolve());
        assertTrue(OpenApiReferenceGuard.parseOptions("file:bad\u0000path", project).isResolve());
    }

    @Test
    void brokenFileIsLeftToTheParser() throws IOException {
        var file = project.resolve("openapi.json");
        Files.writeString(file, "{\"openapi\": ");

        assertTrue(OpenApiReferenceGuard.parseOptions(file.toString(), project).isResolve());
    }

    private void assertRefused(Path file, String message) {
        var refused = assertThrows(RefusedReferenceException.class, () -> read(file, project));
        assertTrue(refused.getMessage().contains(message), refused.getMessage());
    }

    private static OpenAPI read(Path file, Path projectFolder) {
        var location = file.toUri().toString();
        var options = OpenApiReferenceGuard.parseOptions(location, projectFolder);
        return new OpenAPIParser().readLocation(location, null, options).getOpenAPI();
    }

    private int port() {
        return server.getAddress().getPort();
    }

    private String remote(String host) {
        return "http://" + host + ":" + port() + "/Address.json";
    }

    private Path openApi(String version, String ref) throws IOException {
        return Files.writeString(project.resolve("openapi.json"), """
                {"openapi": "%s", "info": {"title": "t", "version": "1"}, "paths": {"/a": {"post": {
                "requestBody": {"content": {"application/json": {"schema": {"$ref": "%s"}}}},
                "responses": {"200": {"description": "ok"}}}}}}""".formatted(version, ref));
    }
}
