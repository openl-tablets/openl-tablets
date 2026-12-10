package org.openl.rules.repository.folder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.file.FileSystemRepository;

class FileChangesFromZipTest {

    @Test
    void walksTheFilesOfTheArchiveAndSkipsItsFolders() throws IOException {
        try (var stream = new ZipInputStream(new ByteArrayInputStream(archive()))) {
            var names = new ArrayList<String>();
            for (var file : new FileChangesFromZip(stream, "/folder")) {
                names.add(file.getData().getName());
            }

            assertEquals(List.of("/folder/first.txt", "/folder/nested/second.txt"), names);
        }
    }

    @Test
    void answersWithoutBeingAskedWhetherThereIsMore() throws IOException {
        try (var stream = new ZipInputStream(new ByteArrayInputStream(archive()))) {
            var it = new FileChangesFromZip(stream, "/folder").iterator();

            assertEquals("/folder/first.txt", it.next().getData().getName());
            assertEquals("/folder/nested/second.txt", it.next().getData().getName());
        }
    }

    @Test
    void askingTwiceWhetherThereIsMoreDoesNotPassAFileBy() throws IOException {
        try (var stream = new ZipInputStream(new ByteArrayInputStream(archive()))) {
            var it = new FileChangesFromZip(stream, "/folder").iterator();

            assertTrue(it.hasNext());
            assertTrue(it.hasNext());
            assertEquals("/folder/first.txt", it.next().getData().getName());
        }
    }

    @Test
    void anExhaustedIterationHasNothingToAnswerWith() throws IOException {
        try (var stream = new ZipInputStream(new ByteArrayInputStream(archive()))) {
            var it = new FileChangesFromZip(stream, "/folder").iterator();
            while (it.hasNext()) {
                it.next();
            }

            assertThrows(NoSuchElementException.class, it::next);
        }
    }

    /**
     * A broken archive is not the whole project: saving it in full fails, and the files of the folder that it did not
     * reach are kept.
     */
    @Test
    void aBrokenArchiveFailsInsteadOfEndingTheProject(@TempDir Path root) throws IOException {
        Files.createDirectories(root.resolve("folder"));
        Files.writeString(root.resolve("folder/kept.txt"), "kept");
        var repository = new FileSystemRepository();
        repository.setRoot(root);
        repository.initialize();
        var folder = new FileData();
        folder.setName("folder");

        try (var stream = new ZipInputStream(new ByteArrayInputStream(cutInTheSecondName()))) {
            var changes = new FileChangesFromZip(stream, "folder");

            assertThrows(UncheckedIOException.class, () -> repository.save(folder, changes, ChangesetType.FULL));
        }
        assertEquals("kept", Files.readString(root.resolve("folder/kept.txt")));
    }

    /**
     * A file whose path leaves the folder fails the save, so that nothing is written beside the folder, and the files
     * of the folder are kept.
     */
    @ParameterizedTest
    @ValueSource(strings = {"../other/evil.txt", "nested/../../evil.txt", "/evil.txt", "..\\evil.txt",
            "nested\\..\\..\\evil.txt", "\\evil.txt", ".."})
    void aFileLeavingTheFolderFailsTheSave(String name, @TempDir Path root) throws IOException {
        Files.createDirectories(root.resolve("folder"));
        Files.writeString(root.resolve("folder/kept.txt"), "kept");
        var repository = new FileSystemRepository();
        repository.setRoot(root);
        repository.initialize();
        var folder = new FileData();
        folder.setName("folder");

        try (var stream = new ZipInputStream(new ByteArrayInputStream(archiveOf(name)))) {
            var changes = new FileChangesFromZip(stream, "folder");

            var e = assertThrows(UncheckedIOException.class,
                    () -> repository.save(folder, changes, ChangesetType.FULL));
            assertEquals("The file '%s' of the archive leaves the folder 'folder'.".formatted(name),
                    e.getCause().getMessage());
        }
        assertEquals("kept", Files.readString(root.resolve("folder/kept.txt")));
        assertFalse(Files.exists(root.resolve("evil.txt")));
        assertFalse(Files.exists(root.resolve("other")));
    }

    /** A name that only looks like a way up stays in the folder. */
    @Test
    void dotsInsideANameStayInTheFolder() throws IOException {
        try (var stream = new ZipInputStream(new ByteArrayInputStream(archiveOf("a..b/..c.txt")))) {
            var names = new ArrayList<String>();
            for (var file : new FileChangesFromZip(stream, "folder")) {
                names.add(file.getData().getName());
            }

            assertEquals(List.of("folder/first.txt", "folder/a..b/..c.txt"), names);
        }
    }

    /** An archive with one entry of the given name, written before the archive is read. */
    private static byte[] archiveOf(String name) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zos = new ZipOutputStream(bytes)) {
            zos.putNextEntry(new ZipEntry("first.txt"));
            zos.write("first".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry(name));
            zos.write("evil".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        return bytes.toByteArray();
    }

    /** The archive, cut in the name of its second entry. */
    private static byte[] cutInTheSecondName() throws IOException {
        var bytes = archive();
        var second = -1;
        for (var i = 1; i < bytes.length - 3 && second < 0; i++) {
            if (bytes[i] == 'P' && bytes[i + 1] == 'K' && bytes[i + 2] == 3 && bytes[i + 3] == 4) {
                second = i;
            }
        }
        assertTrue(second > 0);
        // The fixed part of a header takes 30 bytes, the name of the entry follows it.
        return Arrays.copyOf(bytes, second + 33);
    }

    /** An archive holding one file, one file in a subfolder, and the subfolder entry itself. */
    private static byte[] archive() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zos = new ZipOutputStream(bytes)) {
            zos.putNextEntry(new ZipEntry("first.txt"));
            zos.write("first".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("nested/"));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("nested/second.txt"));
            zos.write("second".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        return bytes.toByteArray();
    }
}
