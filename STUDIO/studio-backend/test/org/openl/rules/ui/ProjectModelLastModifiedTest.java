package org.openl.rules.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A module changes with its file, and a module written as a folder with any Markdown file in it.
 */
class ProjectModelLastModifiedTest {

    @TempDir
    private Path project;

    @Test
    void workbookChangesWithItsFile() throws IOException {
        var workbook = Files.writeString(project.resolve("Main.xlsx"), "v1");
        Files.setLastModifiedTime(workbook, FileTime.fromMillis(1_000_000));

        assertEquals(1_000_000, ProjectModel.lastModified(workbook));
    }

    @Test
    void folderChangesWithAFileRewrittenInIt() throws IOException {
        var folder = Files.createDirectories(project.resolve("rules/Rating"));
        var table = Files.writeString(folder.resolve("premium.md"), "v1");
        Files.setLastModifiedTime(table, FileTime.fromMillis(1_000_000));
        Files.setLastModifiedTime(folder, FileTime.fromMillis(1_000_000));
        var before = ProjectModel.lastModified(folder);

        // Rewritten in place: the folder keeps its own time
        Files.writeString(table, "v2");
        Files.setLastModifiedTime(table, FileTime.fromMillis(2_000_000));
        Files.setLastModifiedTime(folder, FileTime.fromMillis(1_000_000));

        assertNotEquals(before, ProjectModel.lastModified(folder));
        assertEquals(2_000_000, ProjectModel.lastModified(folder));
    }

    /** A workbook in a module folder is a module of its own: its change is no change of the folder module. */
    @Test
    void folderKeepsItsTimeWhenAWorkbookInItChanges() throws IOException {
        var folder = Files.createDirectories(project.resolve("rules/Rating"));
        var table = Files.writeString(folder.resolve("premium.md"), "v1");
        var workbook = Files.writeString(folder.resolve("Common.xlsx"), "v1");
        Files.setLastModifiedTime(table, FileTime.fromMillis(1_000_000));
        Files.setLastModifiedTime(workbook, FileTime.fromMillis(3_000_000));
        Files.setLastModifiedTime(folder, FileTime.fromMillis(1_000_000));

        assertEquals(1_000_000, ProjectModel.lastModified(folder));
    }

    @Test
    void businessPropertiesChangeWithAnyFileOfTheirFolder() throws IOException {
        assertEquals(0, ProjectModel.businessPropertiesLastModified(null));
        assertEquals(0, ProjectModel.businessPropertiesLastModified(project));
        var file = Files.createDirectories(project.resolve("business-properties")).resolve("channel.properties");
        Files.writeString(file, "WEB=Web\n");
        assertTrue(file.toFile().setLastModified(3_000_000));
        assertTrue(file.getParent().toFile().setLastModified(1_000_000));

        assertEquals(3_000_000, ProjectModel.businessPropertiesLastModified(project));
    }
}
