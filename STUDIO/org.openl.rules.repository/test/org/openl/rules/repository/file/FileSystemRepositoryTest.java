package org.openl.rules.repository.file;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Repository;
import org.openl.util.FileLockedException;
import org.openl.util.FileReplacement;
import org.openl.util.IOUtils;

class FileSystemRepositoryTest {

    @TempDir
    Path tmpDir;

    /** A local folder is found at its current version only, which its files make. */
    @Test
    void aLocalFolderIsFoundAtItsCurrentVersionOnly() throws IOException {
        var repo = new LocalRepository();
        repo.setRoot(tmpDir);
        repo.initialize();
        assertSave(repo, "project/rules.xml", "<project/>");
        var current = repo.check("project").getVersion();

        assertNotNull(current);
        assertEquals(current, repo.checkHistory("project", current).getVersion());
        assertNull(repo.checkHistory("project", "older"));
        assertNotNull(repo.checkHistory("project", null));
        assertNull(repo.checkHistory("absent", current));
        try (var item = repo.readHistory("project/rules.xml", null)) {
            assertEquals("<project/>", new String(item.getStream().readAllBytes(), StandardCharsets.UTF_8));
        }
        assertNull(repo.readHistory("project/rules.xml", "older"));
        assertNull(repo.readHistory("absent.xml", null));
    }

    /** A change that deletes a file another program has deleted already finds nothing to do, as Git does. */
    @Test
    void aFolderSaveDeletingAFileThatIsGoneSavesTheRest() throws IOException {
        var repo = new FileSystemRepository();
        repo.setRoot(tmpDir);
        repo.initialize();
        assertSave(repo, "project/rules.xml", "<project/>");
        var project = fileData("project");
        try (var gone = new FileItem(fileData("project/old/Gone.xlsx"), null);
             var kept = new FileItem(fileData("project/Rates.xlsx"), new ByteArrayInputStream("rates".getBytes()))) {
            assertNotNull(repo.save(project, List.of(gone, kept), ChangesetType.DIFF));
        }

        assertRead(repo, "project/Rates.xlsx", "rates");
        assertFalse(Files.exists(tmpDir.resolve("project/old")));
    }

    /**
     * A file the file system refuses to change is reported by its name, and stays as it is. Its folder is made
     * read-only here: on Windows a file Excel holds open is refused the same way. A file of such a folder is still
     * written or copied over itself, as no other file can take its place.
     */
    @Test
    void aFileTheFileSystemRefusesToChangeIsReportedAsLocked() throws IOException {
        var repo = new FileSystemRepository();
        repo.setRoot(tmpDir);
        repo.initialize();
        assertSave(repo, "rules/Bank Rating.xlsx", "as Excel holds it");
        assertSave(repo, "rules/Rates.xlsx", "rates");
        var folder = tmpDir.resolve("rules").toFile();
        assertTrue(folder.setWritable(false));
        try (var deletion = new FileItem(fileData("rules/Bank Rating.xlsx"), null)) {
            // An administrator changes a read-only folder all the same: there is nothing to refuse then.
            assumeFalse(Files.isWritable(folder.toPath()));
            var file = new FileData();
            file.setName("rules/Bank Rating.xlsx");

            assertSave(repo, "rules/Bank Rating.xlsx", "edited");
            var deleted = assertThrows(FileLockedException.class, () -> repo.delete(file));
            var rates = new FileData();
            rates.setName("rules/Rates.xlsx");
            repo.copyHistory("rules/Bank Rating.xlsx", rates, null);
            var rules = new FileData();
            rules.setName("rules");
            var changes = List.of(deletion);
            var deletedWithFolder = assertThrows(FileLockedException.class,
                    () -> repo.save(rules, changes, ChangesetType.DIFF));

            assertEquals("Bank Rating.xlsx", deleted.getFileName());
            assertEquals("Bank Rating.xlsx", deletedWithFolder.getFileName());
            assertRead(repo, "rules/Bank Rating.xlsx", "edited");
            assertRead(repo, "rules/Rates.xlsx", "edited");
        } finally {
            assertTrue(folder.setWritable(true));
        }
    }

    /**
     * A file is written or copied whole: nothing of the write is left beside it, and a read-only file is not
     * replaced. A copy keeps the time its source was modified.
     */
    @Test
    void aFileIsWrittenWholeAndAReadOnlyOneIsReportedAsLocked() throws IOException {
        var repo = new FileSystemRepository();
        repo.setRoot(tmpDir);
        repo.initialize();
        assertSave(repo, "rules/Rates.xlsx", "first");
        assertSave(repo, "rules/Bank Rating.xlsx", "copied");
        var source = tmpDir.resolve("rules/Bank Rating.xlsx");
        Files.setLastModifiedTime(source, FileTime.fromMillis(1_000_000_000_000L));
        var copy = new FileData();
        copy.setName("rules/Rates.xlsx");
        repo.copyHistory("rules/Bank Rating.xlsx", copy, null);
        assertRead(repo, "rules/Rates.xlsx", "copied");
        assertEquals(Files.getLastModifiedTime(source), Files.getLastModifiedTime(tmpDir.resolve("rules/Rates.xlsx")));
        assertSave(repo, "rules/Rates.xlsx", "second");
        try (var files = Files.list(tmpDir.resolve("rules"))) {
            assertEquals(List.of(source, tmpDir.resolve("rules/Rates.xlsx")), files.sorted().toList());
        }
        // One left behind by a write that stopped is no file of the project.
        Files.writeString(tmpDir.resolve("rules/.Rates.xlsx" + FileReplacement.TEMPORARY_SUFFIX), "half");
        assertEquals(List.of("rules/Bank Rating.xlsx", "rules/Rates.xlsx"),
                repo.list("").stream().map(FileData::getName).sorted().toList());

        var file = tmpDir.resolve("rules/Rates.xlsx").toFile();
        assertTrue(file.setWritable(false));
        try (var third = new ByteArrayInputStream("third".getBytes(StandardCharsets.UTF_8))) {
            assumeFalse(file.canWrite());
            var data = new FileData();
            data.setName("rules/Rates.xlsx");

            var refused = assertThrows(FileLockedException.class, () -> repo.save(data, third));
            var copied = assertThrows(FileLockedException.class,
                    () -> repo.copyHistory("rules/Bank Rating.xlsx", data, null));

            assertEquals("Rates.xlsx", refused.getFileName());
            assertEquals("Rates.xlsx", copied.getFileName());
            assertRead(repo, "rules/Rates.xlsx", "second");
        } finally {
            assertTrue(file.setWritable(true));
        }
    }

    @Test
    void createFolderOnDemand() throws IOException {
        var root = tmpDir.resolve("parent/my-repo");

        var repo = new FileSystemRepository();
        repo.setRoot(root);
        repo.initialize();
        assertFalse(Files.exists(root), "Repo folder must not be created after initialize().");

        assertList(repo, "", 0);
        assertFalse(Files.exists(root), "We didn't modify repository. Repo folder must not be created.");

        assertSave(repo, "folder1/text", "The file in the folder");
        assertTrue(Files.exists(root), "We added the file to repo. Repo folder must exist.");

        assertSave(repo, "folder2/text", "The file in the folder");
        assertTrue(Files.exists(root), "We added the file to repo. Repo folder must exist.");

        assertDelete(repo, "folder2/text", true);
        assertTrue(Files.exists(root), "Repo still contains at least 1 file. Repo folder must exist.");

        assertDelete(repo, "folder1/text", true);
        assertFalse(Files.exists(root), "Repo folder must be deleted when all files in it were deleted.");

        assertTrue(Files.exists(root.getParent()), "Repository's base folder must not be deleted: Repo is not responsible for it.");
    }

    @Test
    void saveReadAndList() throws IOException {
        var repo = createRepository();

        assertList(repo, "", 0);
        assertSave(repo, ".override", "The original content");
        assertSave(repo, "first.txt", "The first file in the repository");
        assertSave(repo, "second.txt", "The second file in the repository", modifiedAt());
        assertSave(repo, "third#3", "The third file");
        assertSave(repo, "folder1/text", "The file in the folder");
        assertSave(repo, "very/very/very/deep/folder/text", "The file in the deep folder");
        assertSave(repo, "very/very/deep/folder/text", "The file in the deep folder");
        assertSave(repo, "very/deep/folder/text", "The file in the deep folder");
        assertSave(repo, "very/deep/folder/text2", "The file in the deep folder");
        assertSave(repo, "very/deep/folder/text", "The overridden file in the deep folder");
        assertRead(repo, ".override", "The original content");
        assertSave(repo, ".override", "This new content");
        assertRead(repo, ".override", "This new content");
        assertList(repo, "", 9);
        assertList(repo, "very/deep/folder/", 2);
        assertList(repo, "very/", 4);
        assertList(repo, "folder1/text", 0);
        assertList(repo, "absent/", 0);
    }

    @Test
    void deleteFiles() throws IOException {
        var repo = createRepository();

        assertSave(repo, ".override", "This new content");
        assertDelete(repo, "absent", false);
        assertSave(repo, ".exist", "should be deleted");
        assertDelete(repo, ".exist", true);
        assertDelete(repo, ".exist", false);
        assertSave(repo, ".exist", "Check writing after deleting");
        assertSave(repo, "deep/deep/deep/deep/folder/exist", "Should be deleted with empty folders");
        assertRead(repo, "deep/deep/deep/deep/folder/exist", "Should be deleted with empty folders");
        assertDelete(repo, "deep/deep/deep/deep/folder/exist", true);
        assertNoRead(repo, "deep/deep/deep/deep/folder/exist");
        assertSave(repo, "deep/deep/deep", "Should be able to save after deleting empty folders");
        assertDelete(repo, "deep/deep", true);
        assertList(repo, "", 2);
        assertNoRead(repo, "absent");
        assertRead(repo, ".override", "This new content");
    }

    @Test
    void saveFromZipAndFolders() throws IOException {
        var repo = createRepository();

        try (var stream = createZipInputStream("first", "second", "folder/name", "very/deep/folder/file")) {
            assertSaveFromZip(repo, stream);
        }

        assertSave(repo, "folder", "multiple", modifiedAt(), "folder/file1");
        assertSave(repo, "fol/der/", "text", modifiedAt(), "fol/der/file1", "fol/der/file2");
    }

    @Test
    void listMustStayInsideRoot() throws IOException {
        var root = tmpDir.resolve("repo");
        var repo = new FileSystemRepository();
        repo.setRoot(root);
        repo.initialize();
        assertSave(repo, "folder/text", "The file in the folder");

        // A blank project name resolves to the path "/". It must not escape to the file-system root
        // and walk the whole machine. Out-of-root paths are rejected instead.
        assertThrows(InvalidPathException.class, () -> repo.list("/"), "Absolute path must be rejected");
        assertThrows(InvalidPathException.class, () -> repo.list("../"), "Parent path must be rejected");
        assertThrows(InvalidPathException.class, () -> repo.listFolders("/"), "Absolute path must be rejected");
        assertThrows(InvalidPathException.class, () -> repo.listFolders("../"), "Parent path must be rejected");

        // Valid relative paths keep working.
        assertList(repo, "", 1);
        assertList(repo, "folder/", 1);
    }

    /**
     * A file another program deletes after the repository found it is not found: reading and checking it find
     * nothing, and a listing leaves it out (EPBDS-17364).
     */
    @Test
    void aFileDeletedAfterItIsFoundIsNotFound() throws IOException {
        var repo = new FileSystemRepository() {
            @Override
            protected FileData getFileData(Path file) throws IOException {
                if (file.getFileName().toString().startsWith("gone")) {
                    Files.deleteIfExists(file);
                }
                return super.getFileData(file);
            }
        };
        repo.setRoot(tmpDir);
        repo.initialize();
        Files.createDirectories(tmpDir.resolve("project/gone-folder"));
        Files.createDirectories(tmpDir.resolve("project/folder"));
        Files.writeString(tmpDir.resolve("project/gone.txt"), "deleted");
        Files.writeString(tmpDir.resolve("project/stays.txt"), "stays");

        assertNull(repo.check("project/gone.txt"));
        Files.writeString(tmpDir.resolve("project/gone.txt"), "deleted");
        assertNull(repo.read("project/gone.txt"));
        Files.writeString(tmpDir.resolve("project/gone.txt"), "deleted");
        assertEquals(List.of("project/stays.txt"), repo.list("project/").stream().map(FileData::getName).toList());
        assertEquals(List.of("project/folder"),
                repo.listFolders("project/").stream().map(FileData::getName).toList());
    }

    /** A link to a file is listed as the file, and stamps the version of a local folder as the file does. */
    @Test
    void aLinkToAFileIsListedAndABrokenOneIsNot() throws IOException {
        var repo = new LocalRepository();
        repo.setRoot(tmpDir);
        assertSave(repo, "project/rules.xml", "<project/>");
        assertSave(repo, "target/Rates.xlsx", "rates");
        var version = repo.check("project").getVersion();
        try {
            Files.createSymbolicLink(tmpDir.resolve("project/Rates.xlsx"), tmpDir.resolve("target/Rates.xlsx"));
            Files.createSymbolicLink(tmpDir.resolve("project/Broken.xlsx"), tmpDir.resolve("absent.xlsx"));
        } catch (UnsupportedOperationException | IOException e) {
            assumeTrue(false, "The file system makes no links: " + e);
        }

        var listed = repo.list("project/").stream().map(FileData::getName).sorted().toList();

        assertEquals(List.of("project/Rates.xlsx", "project/rules.xml"), listed);
        assertNotEquals(version, repo.check("project").getVersion());
    }

    /**
     * A file or a folder another program deletes while a folder is walked is left out, and so is the folder walked
     * when it is deleted itself (EPBDS-17364).
     */
    @Test
    void aFileDeletedWhileTheFolderIsWalkedIsLeftOut() throws IOException {
        var repo = createRepository();
        for (var name : List.of("a.txt", "b.txt", "c/d.txt", "e/f/g.txt")) {
            assertSave(repo, "project/" + name, name);
        }
        var walked = new ArrayList<Path>();

        repo.walkListed(tmpDir.resolve("project"), (file, attributes) -> {
            if (walked.isEmpty()) {
                deleteAllBut(tmpDir.resolve("project"), file);
            }
            walked.add(file);
        });
        repo.walkListed(tmpDir.resolve("absent"), (file, attributes) -> walked.add(file));

        assertEquals(1, walked.size(), "Only the file walked before the others were deleted: " + walked);
    }

    /**
     * A folder that cannot be read fails the listing of its folders, rather than giving none: a scan of the projects
     * would take them for deleted (EPBDS-17364).
     */
    @Test
    void aFolderThatCannotBeReadFailsTheListing() throws IOException {
        var repo = createRepository();
        assertSave(repo, "projects/first/rules.xml", "<project/>");
        var folder = tmpDir.resolve("projects").toFile();
        // Windows cannot take the permission away: there is nothing to fail then
        assumeTrue(folder.setReadable(false));
        try {
            // An administrator reads a folder all the same: there is nothing to fail then
            assumeFalse(Files.isReadable(folder.toPath()));

            assertThrows(IOException.class, () -> repo.listFolders("projects/"));
        } finally {
            assertTrue(folder.setReadable(true));
        }
        assertEquals(List.of("projects/first"), repo.listFolders("projects/").stream().map(FileData::getName).toList());
    }

    @Test
    void aFolderThatCannotBeReachedFailsTheListing() throws IOException {
        var repo = createRepository();
        assertSave(repo, "outer/projects/first/rules.xml", "<project/>");
        var outer = tmpDir.resolve("outer").toFile();
        // Windows cannot take the permission away: there is nothing to fail then
        assumeTrue(outer.setExecutable(false));
        try {
            // An administrator reaches a folder all the same: there is nothing to fail then
            assumeFalse(Files.exists(tmpDir.resolve("outer/projects")));

            assertThrows(IOException.class, () -> repo.listFolders("outer/projects/"));
        } finally {
            assertTrue(outer.setExecutable(true));
        }
        assertEquals(List.of("outer/projects/first"),
                repo.listFolders("outer/projects/").stream().map(FileData::getName).toList());
    }

    /**
     * A folder that cannot be reached once it is listed, its parent having lost its permissions meanwhile, fails the
     * listing rather than being left out: a scan of the projects would take it for deleted.
     */
    @Test
    void aFolderThatCannotBeReachedOnceListedFailsTheListing() throws IOException {
        var outer = tmpDir.resolve("outer").toFile();
        var repo = new FileSystemRepository() {
            @Override
            protected FileData getFileData(Path file) throws IOException {
                if (file.endsWith("first")) {
                    assertTrue(outer.setExecutable(false));
                }
                return super.getFileData(file);
            }
        };
        repo.setRoot(tmpDir);
        repo.initialize();
        Files.createDirectories(tmpDir.resolve("outer/projects/first"));
        // Windows cannot take the permission away, and an administrator reaches a folder all the same
        assumeTrue(outer.setExecutable(false));
        var reached = Files.exists(tmpDir.resolve("outer/projects"));
        assertTrue(outer.setExecutable(true));
        assumeFalse(reached);
        try {
            assertThrows(AccessDeniedException.class, () -> repo.listFolders("outer/projects/"));
        } finally {
            assertTrue(outer.setExecutable(true));
        }
    }

    /** A path under a file is not found, as any path that is not there (EPBDS-17364). */
    @Test
    void aPathUnderAFileIsNotFound() throws IOException {
        var repo = createRepository();
        assertSave(repo, "project", "a file, not a folder");

        assertNull(repo.check("project/rules.xml"));
        assertNull(repo.read("project/rules.xml"));
    }

    @Test
    void aFileIsListedAsNoFolders() throws IOException {
        var repo = createRepository();
        assertSave(repo, "projects/rules.xml", "<project/>");

        assertEquals(List.of(), repo.listFolders("projects/rules.xml"));
        assertEquals(List.of(), repo.listFolders("missing/"));
    }

    /** Deletes every file and folder of a folder, but the file and the folders it is in. */
    private static void deleteAllBut(Path folder, Path kept) {
        try (var tree = Files.walk(folder)) {
            for (var path : tree.sorted(Comparator.reverseOrder()).toList()) {
                if (!kept.startsWith(path)) {
                    Files.delete(path);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private FileSystemRepository createRepository() {
        var repo = new FileSystemRepository();
        repo.setRoot(tmpDir);
        repo.initialize();
        return repo;
    }

    private static Date modifiedAt() {
        var calendar = Calendar.getInstance();
        calendar.set(2018, Calendar.NOVEMBER, 25, 10, 11, 12);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTime();
    }

    private void assertNoRead(Repository repo, String name) throws IOException {
        var result = repo.read(name);
        assertNull(result, "Null value should be returned for the absent file");
    }

    private static FileData fileData(String name) {
        var data = new FileData();
        data.setName(name);
        return data;
    }

    private void assertRead(Repository repo, String name, String value) throws IOException {
        try (var result = repo.read(name)) {
            assertNotNull(result, "The file is not found.");
            var data = result.getData();
            assertNotNull(data, "The file descriptor is missing.");
            assertEquals(name, data.getName(), "Wrong file name");
            var stream = result.getStream();
            var text = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            assertEquals(value, text, "Unexpected content in the file.");
        }
    }

    private void assertDelete(Repository repo, String name, boolean expected) throws IOException {
        var fileData = new FileData();
        fileData.setName(name);
        var result = repo.delete(fileData);
        assertEquals(expected, result, "The deleting of the file has been failed");
    }

    private void assertList(Repository repo, String path, int size) throws IOException {
        var list = repo.list(path);
        assertEquals(size, list.size(), "Unexpected size of the directory [" + path + "]");
    }

    private void assertSave(Repository repo, String name, String text) throws IOException {
        assertSave(repo, name, text, null);
    }

    private void assertSave(Repository repo, String name, String text, Date modifiedAt) throws IOException {
        var data = new FileData();
        data.setName(name);
        if (modifiedAt != null) {
            data.setModifiedAt(modifiedAt);
        }

        var result = repo.save(data, IOUtils.toInputStream(text));
        assertEquals(text.length(), result.getSize(), "Wrong file length");
        assertRead(repo, name, text);
        assertEquals(name, result.getName(), "Wrong file name");

        if (modifiedAt != null) {
            assertEquals(modifiedAt, result.getModifiedAt(), "Wrong modifiedAt date");
        }
    }

    private void assertSave(Repository repo,
                            String folderName,
                            String text,
                            Date modifiedAt,
                            String... fileNames) throws IOException {
        var folder = new FileData();
        folder.setName(folderName);
        if (modifiedAt != null) {
            folder.setModifiedAt(modifiedAt);
        }

        var changes = new ArrayList<FileItem>();
        for (String fileName : fileNames) {
            var file = new FileData();
            file.setName(fileName);
            if (modifiedAt != null) {
                file.setModifiedAt(modifiedAt);
            }

            changes.add(new FileItem(file, IOUtils.toInputStream(text)));
        }

        repo.save(folder, changes, ChangesetType.FULL);
        for (String name : fileNames) {
            var result = repo.check(name);
            assertEquals(text.length(), result.getSize(), "Wrong file length");
            assertRead(repo, name, text);
            assertEquals(name, result.getName(), "Wrong file name");

            if (modifiedAt != null) {
                assertEquals(modifiedAt, result.getModifiedAt(), "Wrong modifiedAt date");
            }
        }
    }

    private void assertSaveFromZip(Repository repo, ZipInputStream inputStream) throws IOException {
        ZipEntry entry;
        while ((entry = inputStream.getNextEntry()) != null) {
            var name = entry.getName();
            var text = "Text for file " + name;

            var data = new FileData();
            data.setName(name);
            var result = repo.save(data, inputStream);
            assertEquals(text.length(), result.getSize(), "Wrong file length");
            assertRead(repo, name, text);
            assertEquals(name, result.getName(), "Wrong file name");
        }
    }

    private ZipInputStream createZipInputStream(String... names) throws IOException {
        var byteStream = new ByteArrayOutputStream();
        var outputStream = new ZipOutputStream(byteStream);
        for (String name : names) {
            var entry = new ZipEntry(name);
            outputStream.putNextEntry(entry);
            var text = "Text for file " + name;
            InputStream input = IOUtils.toInputStream(text);
            input.transferTo(outputStream);
            outputStream.closeEntry();
        }
        outputStream.close();
        return new ZipInputStream(new ByteArrayInputStream(byteStream.toByteArray()));
    }

}
