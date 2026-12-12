package org.openl.rules.project.resolving;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.CompiledOpenClass;
import org.openl.rules.project.model.ProjectDescriptor;

class ProjectResourceLoaderTest {

    @TempDir
    Path projectFolder;

    private ProjectResource[] load(String name) {
        var descriptor = new ProjectDescriptor();
        descriptor.setProjectFolder(projectFolder);
        return new ProjectResourceLoader(descriptor, mock(CompiledOpenClass.class)).loadResource(name, false);
    }

    @Test
    void findsResourceOfProject() throws IOException {
        Files.writeString(projectFolder.resolve("openapi.json"), "{}");

        var resources = load("openapi.json");

        assertEquals(1, resources.length);
        assertEquals(projectFolder.resolve("openapi.json").toUri(), Path.of(resources[0].getFile()).toUri());
    }

    @Test
    void doesNotFindResourceOfApplicationClasspath() {
        // rules1.xml is in the root of the test classpath, not in the project
        assertNotNull(getClass().getClassLoader().getResource("rules1.xml"));

        assertEquals(0, load("rules1.xml").length);
    }
}
