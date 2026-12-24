package org.openl.rules.ruleservice.publish.jaxrs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.CompiledOpenClass;
import org.openl.rules.openapi.RefusedReferenceException;
import org.openl.rules.project.model.ProjectDescriptor;

class OpenAPIFileUtilsTest {

    private static final String OPENAPI = """
            {"openapi": "3.0.1", "info": {"title": "t", "version": "1"}, "paths": {"/a": {"post": {
            "requestBody": {"content": {"application/json": {"schema": {"$ref": "%s"}}}},
            "responses": {"200": {"description": "ok"}}}}}}""";

    @TempDir
    Path workspace;

    @Test
    void refusesAProjectWhoseOpenApiFileRefersToAHostThatIsNotAllowed() throws IOException {
        var project = project("http://127.0.0.1:9/Address.json");

        var refused = assertThrows(RefusedReferenceException.class,
                () -> OpenAPIFileUtils.loadOpenAPI(project, mock(CompiledOpenClass.class)));

        assertEquals("The reference 'http://127.0.0.1:9/Address.json' in 'openapi.json' is refused: the host "
                + "'127.0.0.1' is not allowed. To allow it, add the host to the 'openapi.ref.allowed.hosts' setting.",
                refused.getMessage());
    }

    @Test
    void refusesAProjectWhoseOpenApiFileRefersToAFileOutsideIt() throws IOException {
        Files.writeString(workspace.resolve("Address.json"), "{\"type\": \"object\"}");
        var project = project("../Address.json");

        var refused = assertThrows(RefusedReferenceException.class,
                () -> OpenAPIFileUtils.loadOpenAPI(project, mock(CompiledOpenClass.class)));

        assertEquals("The reference '../Address.json' in 'openapi.json' is refused: it leads outside the project.",
                refused.getMessage());
    }

    @Test
    void readsAFileOfTheProjectTheOpenApiFileRefersTo() throws IOException {
        var project = project("./Address.json");
        Files.writeString(project.getProjectFolder().resolve("Address.json"), "{\"type\": \"object\"}");

        var openApi = OpenAPIFileUtils.loadOpenAPI(project, mock(CompiledOpenClass.class));

        assertNotNull(openApi);
        assertNotNull(openApi.getComponents().getSchemas().get("Address"));
    }

    private ProjectDescriptor project(String ref) throws IOException {
        var folder = Files.createDirectories(workspace.resolve("project"));
        Files.writeString(folder.resolve("openapi.json"), OPENAPI.formatted(ref));
        var project = new ProjectDescriptor();
        project.setProjectFolder(folder);
        return project;
    }
}
