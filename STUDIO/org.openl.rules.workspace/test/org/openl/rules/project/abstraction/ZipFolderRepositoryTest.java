package org.openl.rules.project.abstraction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Repository;

class ZipFolderRepositoryTest {

    private static final String ZIP = "DESIGN/rules/Project.zip";

    private Repository delegate;
    private boolean closed;

    @BeforeEach
    void setUp() {
        delegate = mock(Repository.class);
        when(delegate.getId()).thenReturn("design");
        when(delegate.getName()).thenReturn("Design");
    }

    @Test
    void readsAFileOfTheArchive() throws IOException {
        archive();
        var repository = new ZipFolderRepository(delegate, ZIP, null);

        try (var item = repository.read(ZIP + "/rules/Main.xlsx")) {
            assertNotNull(item);
            assertEquals(ZIP + "/rules/Main.xlsx", item.getData().getName());
            assertEquals("main", new String(item.getStream().readAllBytes(), StandardCharsets.UTF_8));
        }
        assertTrue(closed, "the archive is closed with the file");
        verify(delegate, never()).readHistory(ZIP, null);
    }

    @Test
    void returnsNothingAndClosesTheArchiveForAMissingFile() throws IOException {
        archive();
        var repository = new ZipFolderRepository(delegate, ZIP, null);

        assertNull(repository.read(ZIP + "/rules/Missing.xlsx"));
        assertTrue(closed);
    }

    @Test
    void doesNotTakeAFolderOfTheArchiveForAFile() throws IOException {
        archive();
        var repository = new ZipFolderRepository(delegate, ZIP, null);

        assertNull(repository.read(ZIP + "/rules"));
    }

    @Test
    void readsTheArchiveOfTheRevision() throws IOException {
        when(delegate.readHistory(ZIP, "v1")).thenReturn(new FileItem(ZIP, tracked(zip())));
        var repository = new ZipFolderRepository(delegate, ZIP, "v1");

        try (var item = repository.readHistory(ZIP + "/rules.xml", "ignored")) {
            assertNotNull(item);
            assertEquals("<project/>", new String(item.getStream().readAllBytes(), StandardCharsets.UTF_8));
        }
        verify(delegate, never()).read(ZIP);
    }

    @Test
    void failsWhenTheArchiveIsMissing() {
        var repository = new ZipFolderRepository(delegate, ZIP, null);

        var e = assertThrows(FileNotFoundException.class, () -> repository.read(ZIP + "/rules.xml"));
        assertEquals("The 'DESIGN/rules/Project.zip' archive is not found.", e.getMessage());
        assertThrows(FileNotFoundException.class, () -> repository.list(ZIP + "/rules"));
    }

    @Test
    void listsTheFilesUnderAPath() throws IOException {
        archive();
        var repository = new ZipFolderRepository(delegate, ZIP, null);

        var names = repository.list(ZIP + "/rules/").stream().map(FileData::getName).toList();

        assertEquals(List.of(ZIP + "/rules/Main.xlsx", ZIP + "/rules/nested/Other.xlsx"), names);
        assertTrue(closed);
    }

    @Test
    void listsTheHistoryAsTheCurrentFiles() throws IOException {
        archive();
        var repository = new ZipFolderRepository(delegate, ZIP, null);

        var names = repository.listHistory(ZIP + "/rules.xml").stream().map(FileData::getName).toList();

        assertEquals(List.of(ZIP + "/rules.xml"), names);
    }

    @Test
    void describesTheDelegateWithoutVersions() {
        var repository = new ZipFolderRepository(delegate, ZIP, null);

        assertEquals("design", repository.getId());
        assertEquals("Design", repository.getName());
        assertFalse(repository.supports().versions());
        assertFalse(repository.supports().folders());
    }

    @Test
    void isReadOnly() {
        var repository = new ZipFolderRepository(delegate, ZIP, null);
        var data = new FileData();
        var dataList = List.of(data);
        var stream = InputStream.nullInputStream();

        assertThrows(UnsupportedOperationException.class, () -> repository.check(ZIP));
        assertThrows(UnsupportedOperationException.class, () -> repository.save(data, stream));
        assertThrows(UnsupportedOperationException.class, () -> repository.save(List.of()));
        assertThrows(UnsupportedOperationException.class, () -> repository.save(data, List.of(), ChangesetType.FULL));
        assertThrows(UnsupportedOperationException.class, () -> repository.delete(data));
        assertThrows(UnsupportedOperationException.class, () -> repository.delete(dataList));
        assertThrows(UnsupportedOperationException.class, () -> repository.deleteHistory(data));
        assertThrows(UnsupportedOperationException.class, () -> repository.copyHistory(ZIP, data, "v1"));
        assertThrows(UnsupportedOperationException.class, () -> repository.checkHistory(ZIP, "v1"));
        assertThrows(UnsupportedOperationException.class, () -> repository.listFolders(ZIP));
        assertThrows(UnsupportedOperationException.class, () -> repository.listFiles(ZIP, "v1"));
        assertThrows(UnsupportedOperationException.class, () -> repository.setListener(() -> {
        }));
    }

    private void archive() throws IOException {
        when(delegate.read(ZIP)).thenAnswer(invocation -> new FileItem(ZIP, tracked(zip())));
    }

    private ByteArrayInputStream tracked(byte[] bytes) {
        closed = false;
        return new ByteArrayInputStream(bytes) {
            @Override
            public void close() throws IOException {
                closed = true;
                super.close();
            }
        };
    }

    private static byte[] zip() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            add(zip, "rules.xml", "<project/>");
            zip.putNextEntry(new ZipEntry("rules/"));
            zip.closeEntry();
            add(zip, "rules/Main.xlsx", "main");
            add(zip, "rules/nested/Other.xlsx", "other");
            add(zip, "docs/README.md", "readme");
        }
        return bytes.toByteArray();
    }

    private static void add(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
