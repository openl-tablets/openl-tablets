package org.openl.rules.project.abstraction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.common.ProjectException;
import org.openl.rules.repository.file.FileSystemRepository;

class ProjectTagsTest {

    @TempDir
    Path root;

    @Test
    void readsTheTagsOfTheProject() throws IOException {
        var project = projectWithTags();

        assertEquals(Map.of("Status", "Draft"), new ProjectTags(project).getTags());
    }

    /**
     * A project whose folder another program deletes after its files were listed has no tags, and its files tell
     * they are not found (EPBDS-17364).
     */
    @Test
    void aProjectDeletedOnDiskHasNoTags() throws Exception {
        var project = projectWithTags();
        assertTrue(project.hasArtefact(ProjectTags.TAGS_FILE_NAME), "The files of the project are listed");
        var tags = (AProjectResource) project.getArtefact(ProjectTags.TAGS_FILE_NAME);
        Files.delete(root.resolve("beta/proj-b/tags.properties"));

        assertEquals(Map.of(), new ProjectTags(project).getTags());
        var failure = assertThrows(ProjectException.class, tags::getContent);
        assertInstanceOf(FileNotFoundException.class, failure.getCause());
    }

    /** The tags saved are the tags of the project, until other tags are saved, and removing them all leaves none. */
    @Test
    void theSavedTagsAreTheTagsOfTheProject() throws Exception {
        var tags = new RulesProjectTags(projectWithTags());
        var saved = new HashMap<>(Map.of("Status", "Approved"));

        tags.saveTags(saved);
        saved.put("Domain", "Policy");
        assertEquals(Map.of("Status", "Approved"), tags.getTags());

        tags.saveTags(Map.of());
        assertEquals(Map.of(), tags.getTags());
        assertFalse(Files.exists(root.resolve("beta/proj-b/tags.properties")));
    }

    private AProject projectWithTags() throws IOException {
        Files.createDirectories(root.resolve("beta/proj-b"));
        Files.writeString(root.resolve("beta/proj-b/tags.properties"), "Status=Draft\n");
        var repository = new FileSystemRepository();
        repository.setRoot(root);
        repository.initialize();
        return new AProject(repository, "beta/proj-b");
    }
}
