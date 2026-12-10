package org.openl.rules.repository.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import static org.openl.rules.repository.git.TestGitUtils.createFileData;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.util.FS;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.FileItem;

/**
 * A symbolic link committed to the remote repository never lets a save write outside the local working tree, and a
 * full save of a folder removes the links it leaves out as any other file. A link that leads to nothing is deleted as
 * any other file.
 *
 * @author Yury Molchan
 */
class GitRepositorySymbolicLinkTest {
    private static final String REPO_ID = "design";
    private static final String BRANCH = "master";

    @TempDir
    private Path root;
    @AutoClose
    private GitRepository repo;
    private Path outside;

    @BeforeEach
    void setUp() throws IOException, GitAPIException {
        assumeTrue(FS.DETECTED.supportsSymlinks(), "The file system has no symbolic links");
        outside = Files.createDirectories(root.resolve("outside"));
        Files.writeString(outside.resolve("target.txt"), "untouched");
        var remote = root.resolve("remote");
        try (var git = Git.init().setDirectory(remote.toFile()).setInitialBranch(BRANCH).call()) {
            var project = Files.createDirectories(remote.resolve("rules/project1"));
            Files.writeString(project.resolve("rules.xml"), "<project/>");
            Files.createSymbolicLink(project.resolve("folder"), outside);
            Files.createSymbolicLink(project.resolve("file.txt"), outside.resolve("target.txt"));
            Files.createSymbolicLink(project.resolve("dangling.txt"), outside.resolve("absent.txt"));
            git.add().addFilepattern(".").call();
            git.commit().setMessage("Initial commit").setCommitter("User 1", "user1@email.to").call();
        }
        repo = TestGitUtils.openRepository(REPO_ID,
                remote.toUri().toString(),
                root.resolve("local").toFile(),
                root.resolve("repositories").toString(),
                BRANCH,
                true,
                true);
    }

    @Test
    void aFileIsNotSavedThroughALinkedFolder() {
        var data = createFileData("rules/project1/folder/evil.txt", "evil");

        var e = assertThrows(IOException.class, () -> repo.save(data, content("evil")));

        assertEquals("The path 'rules/project1/folder/evil.txt' goes through the symbolic link 'folder'.",
                e.getMessage());
        assertFalse(Files.exists(outside.resolve("evil.txt")));
    }

    @Test
    void aLinkedFileIsNotOverwritten() throws IOException {
        var data = createFileData("rules/project1/file.txt", "evil");

        assertThrows(IOException.class, () -> repo.save(data, content("evil")));

        assertEquals("untouched", Files.readString(outside.resolve("target.txt")));
    }

    @Test
    void aFolderSaveDoesNotWriteThroughALinkedFolder() {
        var folder = createFileData("rules/project1", "");
        var files = List.of(new FileItem("rules/project1/rules.xml", content("<project/>")),
                new FileItem("rules/project1/folder/evil.txt", content("evil")));

        assertThrows(IOException.class, () -> repo.save(folder, files, ChangesetType.DIFF));

        assertFalse(Files.exists(outside.resolve("evil.txt")));
    }

    @Test
    void aFullSaveRemovesTheLinksItLeavesOut() throws IOException {
        Files.writeString(outside.resolve("kept.txt"), "kept");
        var folder = createFileData("rules/project1", "");

        repo.save(folder, List.of(new FileItem("rules/project1/rules.xml", content("<project/>"))), ChangesetType.FULL);

        assertNull(repo.check("rules/project1/folder"));
        assertNull(repo.check("rules/project1/file.txt"));
        assertNull(repo.check("rules/project1/dangling.txt"));
        assertEquals("untouched", Files.readString(outside.resolve("target.txt")));
        assertEquals("kept", Files.readString(outside.resolve("kept.txt")));
    }

    @Test
    void aLinkToNothingIsDeleted() throws IOException {
        var data = createFileData("rules/project1/dangling.txt", "");

        assertTrue(repo.delete(data));

        assertNull(repo.check("rules/project1/dangling.txt"));
    }

    @Test
    void aFolderSaveDeletesALinkToNothing() throws IOException {
        var folder = createFileData("rules/project1", "");
        var deleted = createFileData("rules/project1/dangling.txt", "");

        repo.save(folder, List.of(new FileItem(deleted, null)), ChangesetType.DIFF);

        assertNull(repo.check("rules/project1/dangling.txt"));
    }

    private static ByteArrayInputStream content(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
