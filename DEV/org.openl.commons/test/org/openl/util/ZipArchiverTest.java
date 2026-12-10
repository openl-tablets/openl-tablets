package org.openl.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ZipArchiverTest {

    @TempDir
    Path folder;

    @Test
    void copiesTheEntriesOfAnotherArchiveUnderAPrefix() throws IOException {
        var source = zip("source.zip", "rules.xml", "rules/Main.xlsx", "rules-deploy.xml");
        var target = folder.resolve("target.zip");

        try (var archiver = new ZipArchiver(target)) {
            archiver.addZipEntries(source.toFile(), "dep", name -> !"rules-deploy.xml".equals(name));
        }

        assertEquals(Map.of("dep/rules.xml", "rules.xml", "dep/rules/Main.xlsx", "rules/Main.xlsx"), entries(target));
    }

    @ParameterizedTest
    @ValueSource(strings = {"../escaped.txt", "rules/../../escaped.txt", "rules\\..\\..\\escaped.txt"})
    void refusesAnEntryThatLeavesThePrefix(String entryName) throws IOException {
        var source = zip("source.zip", entryName).toFile();
        var target = folder.resolve("target.zip");

        try (var archiver = new ZipArchiver(target)) {
            assertThrows(SecurityException.class, () -> archiver.addZipEntries(source, "dep"));
        }
    }

    @Test
    void keepsAnEntryThatComesBackIntoThePrefix() throws IOException {
        var source = zip("source.zip", "rules/../rules.xml");
        var target = folder.resolve("target.zip");

        try (var archiver = new ZipArchiver(target)) {
            archiver.addZipEntries(source.toFile(), "dep/");
        }

        assertEquals(Map.of("dep/rules/../rules.xml", "rules/../rules.xml"), entries(target));
    }

    @Test
    void packsTheDescriptorsFirstAndTheEmptyFolders() throws IOException {
        var project = Files.createDirectories(folder.resolve("project"));
        Files.writeString(project.resolve("Main.xlsx"), "main");
        Files.writeString(project.resolve("rules.xml"), "descriptor");
        Files.writeString(project.resolve("rules-deploy.xml"), "deployment");
        Files.createDirectories(project.resolve("empty"));
        Files.createDirectories(project.resolve("rules"));
        Files.writeString(project.resolve("rules/Other.xlsx"), "other");
        var target = folder.resolve("project.zip");

        ZipUtils.archive(project.toFile(), target.toFile());

        var names = new ArrayList<>(entries(target).keySet());
        assertEquals(List.of("rules.xml", "rules-deploy.xml"), names.subList(0, 2));
        assertEquals(List.of("Main.xlsx", "empty/", "rules-deploy.xml", "rules.xml", "rules/Other.xlsx"),
                names.stream().sorted().toList());
    }

    @Test
    void packsTheGivenDescriptorInPlaceOfTheFile() throws IOException {
        var project = Files.createDirectories(folder.resolve("project"));
        Files.writeString(project.resolve("Main.xlsx"), "main");
        Files.writeString(project.resolve("rules.xml"), "descriptor");
        var target = folder.resolve("project.zip");

        try (var archiver = new ZipArchiver(target)) {
            ProjectPackager.addOpenLProject(project.toFile(),
                    new String[]{"Main.xlsx", "rules.xml"},
                    "replaced".getBytes(StandardCharsets.UTF_8),
                    archiver);
        }

        assertEquals(Map.of("rules.xml", "replaced", "Main.xlsx", "main"), entries(target));
    }

    /** Creates an archive whose entries hold their own names. */
    private Path zip(String name, String... entryNames) throws IOException {
        var file = folder.resolve(name);
        try (var zos = new ZipOutputStream(Files.newOutputStream(file))) {
            for (var entryName : entryNames) {
                zos.putNextEntry(new ZipEntry(entryName));
                zos.write(entryName.getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
        return file;
    }

    /** The names of the entries of the archive in their order, with their contents. */
    private static Map<String, String> entries(Path archive) throws IOException {
        var result = new LinkedHashMap<String, String>();
        try (var zip = new ZipFile(archive.toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                try (var in = zip.getInputStream(entry)) {
                    result.put(entry.getName(), new String(in.readAllBytes(), StandardCharsets.UTF_8));
                }
            }
        }
        return result;
    }
}
