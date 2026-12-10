package org.openl.rules.project.instantiation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.table.properties.model.PropertyModelLoader;

/**
 * Reads the files of the business properties folder of a project, kept in a folder or in an archive.
 */
class BusinessPropertiesTest {

    @TempDir
    private Path project;

    private void write(Path root, String file, byte[] content) throws IOException {
        var path = root.resolve(BusinessProperties.FOLDER).resolve(file);
        Files.createDirectories(path.getParent());
        Files.write(path, content);
    }

    private void write(Path root, String file, String text) throws IOException {
        write(root, file, text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void readsNothingOfAProjectWithoutTheFolder() {
        assertTrue(BusinessProperties.read(project).isEmpty());
    }

    @Test
    void readsTheDimensionsAndThePriorityAndLeavesOutTheDocumentation() throws IOException {
        write(project, "channel.properties", "WEB=Web\n");
        write(project, "priority.conf", "channel\n");
        write(project, "README.md", "# Channels\n");
        write(project, "logo.png", new byte[]{(byte) 0x89, 'P', 'N', 'G'});

        assertEquals(Map.of("channel.properties", "WEB=Web\n", "priority.conf", "channel\n"),
                BusinessProperties.read(project));
    }

    @Test
    void givesTheFileOfASubfolderWithNoText() throws IOException {
        write(project, "old/channel.properties", "WEB=Web\n");
        write(project, "old/notes.txt", "kept\n");

        assertEquals(Map.of("old/channel.properties", "", "old/notes.txt", ""), BusinessProperties.read(project));
    }

    @Test
    void dropsTheByteOrderMarkAndTellsAFileThatIsNoText() throws IOException {
        write(project, "channel.properties", "﻿WEB=Web\n");
        write(project, "segment.properties", new byte[]{(byte) 0xC3, (byte) 0x28});

        var files = BusinessProperties.read(project);

        assertEquals("WEB=Web\n", files.get("channel.properties"));
        assertEquals(PropertyModelLoader.NOT_A_TEXT, files.get("segment.properties"));
    }

    @Test
    void readsTheFolderOfAProjectKeptInAnArchive() throws IOException {
        var zip = project.resolve("project.zip");
        try (var archive = FileSystems.newFileSystem(URI.create("jar:" + zip.toUri()), Map.of("create", "true"))) {
            var root = archive.getPath("/");
            write(root, "channel.properties", "WEB=Web\n");
            write(root, "old/segment.properties", "SMALL=Small\n");

            var files = BusinessProperties.read(root);

            assertEquals(List.of("channel.properties", "old/segment.properties"), List.copyOf(files.keySet()));
            assertEquals("WEB=Web\n", files.get("channel.properties"));
        }
    }
}
