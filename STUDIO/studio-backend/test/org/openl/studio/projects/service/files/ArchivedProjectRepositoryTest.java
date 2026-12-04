package org.openl.studio.projects.service.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.api.UserInfo;
import org.openl.util.FileUtils;

/**
 * The files of a project a repository without folders keeps as one archive, written one by one: each write is a
 * commit of the whole archive by the current user.
 */
class ArchivedProjectRepositoryTest {

    private static final String PROJECT = "DESIGN/rules/Project1";

    private final Repository design = mock(Repository.class);
    private final List<FileData> commits = new CopyOnWriteArrayList<>();
    private volatile byte[] archive;
    private ArchivedProjectRepository repository;

    @BeforeEach
    void storeTheArchive() throws IOException {
        archive = zip(Map.of("rules.xml", "<project/>", "rules/Main.xlsx", "workbook", "rules/Model/Driver.md", "md"));
        when(design.read(PROJECT)).thenAnswer(invocation -> new FileItem(PROJECT, new ByteArrayInputStream(archive)));
        when(design.save(any(FileData.class), any(InputStream.class))).thenAnswer(invocation -> {
            commits.add(invocation.getArgument(0));
            archive = invocation.<InputStream>getArgument(1).readAllBytes();
            return invocation.getArgument(0);
        });
        repository = new ArchivedProjectRepository(design, PROJECT, () -> new UserInfo("jdoe"));
    }

    @Test
    void theFilesOfTheArchiveAreReadAsThoseOfAFolder() throws IOException {
        assertTrue(repository.supports().folders());
        assertEquals(List.of(PROJECT + "/rules/Main.xlsx", PROJECT + "/rules/Model/Driver.md"),
                names(repository.list(PROJECT + "/rules/")));
        assertEquals(3, repository.list(PROJECT + "/").size());
        assertEquals("workbook", text(repository.read(PROJECT + "/rules/Main.xlsx")));
        assertEquals(PROJECT + "/rules/Main.xlsx", repository.check(PROJECT + "/rules/Main.xlsx").getName());
        assertNull(repository.read(PROJECT + "/missing.txt"));
        assertNull(repository.check(PROJECT + "/missing.txt"));
    }

    @Test
    void aFileSavedIsCommittedWithTheArchive() throws IOException {
        var data = new FileData();
        data.setName(PROJECT + "/docs/notes.txt");

        repository.save(data, content("notes"));

        assertEquals(Map.of("rules.xml", "<project/>", "rules/Main.xlsx", "workbook", "rules/Model/Driver.md", "md",
                "docs/notes.txt", "notes"), unzip(archive));
        assertCommit("Save notes.txt");
    }

    @Test
    void filesSavedTogetherAreOneCommit() throws IOException {
        repository.save(List.of(new FileItem(PROJECT + "/a.txt", content("a")),
                new FileItem(PROJECT + "/rules.xml", content("<new/>"))));

        assertEquals("a", unzip(archive).get("a.txt"));
        assertEquals("<new/>", unzip(archive).get("rules.xml"));
        assertCommit("Save files");
    }

    @Test
    void aChangesetAddsAndDeletesFiles() throws IOException {
        var folder = new FileData();
        folder.setName(PROJECT);
        folder.setComment("Upload files to docs");

        repository.save(folder, List.of(new FileItem(PROJECT + "/docs/a.txt", content("a")),
                new FileItem(PROJECT + "/rules/Model", null)), ChangesetType.DIFF);

        assertEquals(Map.of("rules.xml", "<project/>", "rules/Main.xlsx", "workbook", "docs/a.txt", "a"),
                unzip(archive));
        assertCommit("Upload files to docs");
    }

    @Test
    void aFullChangesetLeavesTheFolderWithItsFilesOnly() throws IOException {
        var folder = new FileData();
        folder.setName(PROJECT + "/rules/");

        repository.save(folder, List.of(new FileItem(PROJECT + "/rules/New.xlsx", content("new"))), ChangesetType.FULL);

        assertEquals(Map.of("rules.xml", "<project/>", "rules/New.xlsx", "new"), unzip(archive));
        assertCommit("Update files");
    }

    @Test
    void aFolderDeletedTakesItsFiles() throws IOException {
        var folder = new FileData();
        folder.setName(PROJECT + "/rules");

        assertTrue(repository.delete(folder));

        assertEquals(Map.of("rules.xml", "<project/>"), unzip(archive));
        assertCommit("Delete rules");
    }

    @Test
    void deletingWhatTheArchiveDoesNotHoldCommitsNothing() throws IOException {
        var missing = new FileData();
        missing.setName(PROJECT + "/missing.txt");

        assertFalse(repository.delete(List.of(missing)));

        assertTrue(commits.isEmpty());
    }

    @Test
    void aProjectWithoutAnArchiveHoldsNoFiles() throws IOException {
        when(design.read(PROJECT)).thenReturn(null);

        assertTrue(repository.list(PROJECT + "/").isEmpty());
    }

    @Test
    void changesOfOneArchiveMadeAtOnceKeepEachOther() throws Exception {
        var writers = 8;
        // Another view of the same archive, as another request builds it, waits for the same lock.
        var other = new ArchivedProjectRepository(design, PROJECT, () -> new UserInfo("jdoe"));
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(writers)) {
            var saves = new ArrayList<Future<FileData>>();
            for (var i = 0; i < writers; i++) {
                var view = i % 2 == 0 ? repository : other;
                var data = new FileData();
                data.setName(PROJECT + "/docs/file" + i + ".txt");
                saves.add(pool.submit(() -> {
                    start.await();
                    return view.save(data, content(data.getName()));
                }));
            }
            start.countDown();
            for (var save : saves) {
                save.get();
            }
        }

        assertEquals(3 + writers, unzip(archive).size());
        assertEquals(writers, commits.size());
    }

    @Test
    void aFailedChangeLeavesTheArchiveFreeForTheNextOne() throws Exception {
        when(design.save(any(FileData.class), any(InputStream.class)))
                .thenThrow(new IOException("The database is down."))
                .thenAnswer(invocation -> {
                    commits.add(invocation.getArgument(0));
                    archive = invocation.<InputStream>getArgument(1).readAllBytes();
                    return invocation.getArgument(0);
                });
        var data = new FileData();
        data.setName(PROJECT + "/docs/notes.txt");
        var failed = content("first");

        assertThrows(IOException.class, () -> repository.save(data, failed));

        // Another request runs on another thread: it would wait for good if the failed change kept the lock.
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> repository.save(data, content("second")));
        assertEquals("second", unzip(archive).get("docs/notes.txt"));
    }

    @Test
    void aChangeWhoseTemporaryFileCannotBeMadeLeavesTheArchiveFree() throws Exception {
        var data = new FileData();
        data.setName(PROJECT + "/docs/notes.txt");
        // A static mock answers on its own thread only: the next request, on another thread, makes its file.
        try (var files = mockStatic(FileUtils.class, CALLS_REAL_METHODS)) {
            files.when(() -> FileUtils.createPrivateTempFile(anyString(), anyString()))
                    .thenThrow(new IOException("No space left on device"));
            var failed = content("first");

            assertThrows(IOException.class, () -> repository.save(data, failed));
        }

        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> repository.save(data, content("second")));
        assertEquals("second", unzip(archive).get("docs/notes.txt"));
    }

    @Test
    void historyIsReadFromTheDesignRepository() {
        assertThrows(UnsupportedOperationException.class, () -> repository.listHistory(PROJECT));
        assertThrows(UnsupportedOperationException.class, () -> repository.readHistory(PROJECT, "1"));
    }

    private void assertCommit(String comment) {
        assertEquals(1, commits.size());
        var commit = commits.getFirst();
        assertEquals(PROJECT, commit.getName());
        // The size is declared before the archive is read, as a repository such as AWS S3 needs it.
        assertEquals(archive.length, commit.getSize());
        assertEquals("jdoe", commit.getAuthor().getName());
        assertEquals(comment, commit.getComment());
    }

    private static InputStream content(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    private static List<String> names(List<FileData> files) {
        return files.stream().map(FileData::getName).sorted().toList();
    }

    private static String text(FileItem item) throws IOException {
        try (var stream = item.getStream()) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static byte[] zip(Map<String, String> files) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(out)) {
            for (var file : new LinkedHashMap<>(files).entrySet()) {
                zip.putNextEntry(new ZipEntry(file.getKey()));
                zip.write(file.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }

    private static Map<String, String> unzip(byte[] bytes) throws IOException {
        var files = new LinkedHashMap<String, String>();
        try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                files.put(entry.getName(), new String(zip.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return files;
    }
}
