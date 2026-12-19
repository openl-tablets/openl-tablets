package org.openl.rules.repository.folder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.repository.api.FileItem;

class FileChangesFromFolderTest {

    @Test
    void testIterator() throws IOException {
        var actualEntries = executeIterator("test-resources/archive.zip", root -> new FileChangesFromFolder(root, ""));
        assertEquals(7, actualEntries.size());
        assertSizeEquals(23, actualEntries.get("/deployment.yaml"));
        assertSizeEquals(290, actualEntries.get("/project1/rules-deploy.xml"));
        assertSizeEquals(8403, actualEntries.get("/project1/Project1-Main.xlsx"));
        assertSizeEquals(318, actualEntries.get("/project1/rules.xml"));
        assertSizeEquals(8235, actualEntries.get("/project2/rules/Project2-Main.xlsx"));
        assertSizeEquals(191, actualEntries.get("/project2/rules.xml"));
        assertSizeEquals(290, actualEntries.get("/project2/rules-deploy.xml"));
    }

    @Test
    void testIterator2() throws IOException {
        var actualEntries = executeIterator("test-resources/archive.zip",
                root -> new FileChangesFromFolder(root,
                        "/root-folder",
                        path -> !Objects.equals(path.toString(), "/deployment.yaml"),
                        new FileAdaptor() {
                            @Override
                            public boolean accept(Path path) {
                                return Objects.equals(path.toString(), "/project2/rules.xml");
                            }

                            @Override
                            public InputStream apply(InputStream inputStream) {
                                return new ByteArrayInputStream(
                                        "Lorem ipsum dolor sit amet, consectetur adipiscing elit. Vivamus ut magna quam."
                                                .getBytes(StandardCharsets.UTF_8));
                            }
                        }));

        assertEquals(6, actualEntries.size());
        assertSizeEquals(290, actualEntries.get("/root-folder/project1/rules-deploy.xml"));
        assertSizeEquals(8403, actualEntries.get("/root-folder/project1/Project1-Main.xlsx"));
        assertSizeEquals(318, actualEntries.get("/root-folder/project1/rules.xml"));
        assertSizeEquals(8235, actualEntries.get("/root-folder/project2/rules/Project2-Main.xlsx"));
        assertSizeEquals(
                "Lorem ipsum dolor sit amet, consectetur adipiscing elit. Vivamus ut magna quam."
                        .getBytes(StandardCharsets.UTF_8).length,
                actualEntries.get("/root-folder/project2/rules.xml"));
        assertSizeEquals(290, actualEntries.get("/root-folder/project2/rules-deploy.xml"));
    }

    @Test
    void namesTheFilesOfAFolderByTheirPathsUnderIt(@TempDir Path folder) throws IOException {
        Files.writeString(folder.resolve("rules.xml"), "<project/>");
        Files.createDirectories(folder.resolve("rules"));
        Files.writeString(folder.resolve("rules/Main.xlsx"), "Main");

        var names = new ArrayList<String>();
        try (var changes = new FileChangesFromFolder(folder, "DESIGN/Project")) {
            for (FileItem item : changes) {
                item.getStream().close();
                names.add(item.getData().getName());
            }
        }

        assertEquals(List.of("DESIGN/Project/rules.xml", "DESIGN/Project/rules/Main.xlsx"), names.stream().sorted()
                .toList());
    }

    @Test
    void closesTheStreamOfEachFileOnceTheNextIsTakenOrTheChangesAreClosed(@TempDir Path folder) throws IOException {
        Files.writeString(folder.resolve("a.txt"), "a");
        Files.writeString(folder.resolve("b.txt"), "b");
        var opened = new ArrayList<ClosingStream>();
        FileAdaptor recording = new FileAdaptor() {
            @Override
            public boolean accept(Path path) {
                return true;
            }

            @Override
            public InputStream apply(InputStream inputStream) {
                var stream = new ClosingStream(inputStream);
                opened.add(stream);
                return stream;
            }
        };

        try (var changes = new FileChangesFromFolder(folder, "", path -> true, recording)) {
            var items = changes.iterator();
            items.next();
            items.next();
            assertTrue(opened.getFirst().closed);
            assertFalse(opened.getLast().closed);
        }

        assertEquals(2, opened.size());
        assertTrue(opened.getLast().closed);
    }

    private static final class ClosingStream extends FilterInputStream {
        private boolean closed;

        private ClosingStream(InputStream in) {
            super(in);
        }

        @Override
        public void close() throws IOException {
            closed = true;
            super.close();
        }
    }

    private static void assertSizeEquals(int expectedSize, byte[] arr) {
        assertNotNull(arr);
        assertEquals(expectedSize, arr.length);
    }

    private static Map<String, byte[]> executeIterator(String pathToArchive,
                                                       FileChangesFactory factory) throws IOException {
        var actualEntries = new HashMap<String, byte[]>();
        try (FileSystem fs = openFileSystem(pathToArchive)) {
            try (var changes = factory.create(fs.getPath("/"))) {
                for (FileItem item : changes) {
                    try (var source = item.getStream()) {
                        var target = new ByteArrayOutputStream();
                        source.transferTo(target);
                        actualEntries.put(item.getData().getName(), target.toByteArray());
                    }
                }
            }
        }
        return actualEntries;
    }

    private interface FileChangesFactory {

        FileChangesFromFolder create(Path root) throws IOException;

    }

    private static FileSystem openFileSystem(String archive) throws IOException {
        return FileSystems.newFileSystem(Path.of(archive), Thread.currentThread().getContextClassLoader());
    }

}
