package org.openl.rules.ruleservice.conf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import org.openl.rules.common.ProjectException;
import org.openl.rules.project.abstraction.IProject;
import org.openl.rules.project.abstraction.IProjectArtefact;
import org.openl.rules.project.abstraction.IProjectResource;

/**
 * Reads the files of a deployed project, such as the configuration of its Kafka services.
 */
class ResourceLoaderImplTest {

    private final IProject project = mock(IProject.class);
    private final ResourceLoaderImpl loader = new ResourceLoaderImpl(project);

    @Test
    void readsAFileOfTheProject() throws Exception {
        var file = mock(IProjectResource.class);
        when(file.getContent()).thenReturn(new ByteArrayInputStream("topic: a".getBytes(StandardCharsets.UTF_8)));
        when(project.getArtefact("kafka-deploy.yaml")).thenReturn(file);

        var resource = loader.getResource("kafka-deploy.yaml");

        assertTrue(resource.exists());
        try (var stream = resource.getResourceAsStream()) {
            assertEquals("topic: a", new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @Test
    void findsNoFileTheProjectHasNot() throws Exception {
        when(project.getArtefact("missing.yaml")).thenThrow(new ProjectException("Cannot find 'missing.yaml'."));

        var resource = loader.getResource("missing.yaml");

        assertFalse(resource.exists());
        assertThrows(IOException.class, resource::getResourceAsStream);
    }

    @Test
    void findsNoFileInAFolder() throws Exception {
        var folder = mock(IProjectArtefact.class);
        when(project.getArtefact("rules")).thenReturn(folder);

        assertFalse(loader.getResource("rules").exists());
        assertFalse(loader.getResource("absent").exists());
    }

    @Test
    void tellsAFileThatCannotBeRead() throws Exception {
        var file = mock(IProjectResource.class);
        var failure = new ProjectException("Cannot read.");
        when(file.getContent()).thenThrow(failure);
        when(project.getArtefact("kafka-deploy.yaml")).thenReturn(file);

        var resource = loader.getResource("kafka-deploy.yaml");

        assertTrue(resource.exists());
        var e = assertThrows(IOException.class, resource::getResourceAsStream);
        assertInstanceOf(ProjectException.class, e.getCause());
    }
}
