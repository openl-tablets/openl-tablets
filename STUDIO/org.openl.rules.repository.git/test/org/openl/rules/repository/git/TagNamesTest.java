package org.openl.rules.repository.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.File;
import java.io.IOException;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.revwalk.RevCommit;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TagNamesTest {

    @TempDir
    private File root;
    @AutoClose
    private Git git;

    private File local;
    private RevCommit first;
    private RevCommit second;

    @BeforeEach
    void setUp() throws Exception {
        local = new File(root, "repository");
        git = Git.init().setDirectory(local).setInitialBranch("master").call();
        first = commit("first");
        second = commit("second");
    }

    @Test
    void namesACommitByItsTagOrItsId() throws Exception {
        git.tag().setObjectId(first).setName("annotated").setMessage("Annotated").call();
        var third = commit("third");
        git.tag().setObjectId(third).setName("lightweight").setAnnotated(false).call();

        var names = new TagNames();

        assertEquals("annotated", names.of(git, first));
        assertEquals("lightweight", names.of(git, third));
        assertEquals(second.getName(), names.of(git, second));
    }

    @Test
    void aCommitWithSeveralTagsIsNamedByTheFirstInTheTagList() throws Exception {
        git.tag().setObjectId(first).setName("b-tag").call();
        git.tag().setObjectId(first).setName("a-tag").call();

        assertEquals("a-tag", new TagNames().of(git, first));
    }

    @Test
    void keepsTheNamesUntilTheyAreForgotten() throws Exception {
        var names = new TagNames();
        assertEquals(first.getName(), names.of(git, first));

        git.tag().setObjectId(first).setName("v1").call();
        assertEquals(first.getName(), names.of(git, first), "The tags are read once");

        names.forget();
        assertEquals("v1", names.of(git, first));
    }

    /**
     * A commit tagged outside OpenL Studio is named by its tag once the changes monitor sees the head of the branch
     * moved.
     */
    @Test
    void aHeadMovedOutsideForgetsTheNames() throws Exception {
        try (var repo = newRepository()) {
            // The monitor reads the head as it starts
            repo.setListener(TagNamesTest::ignore);
            assertEquals(second.getName(), versionOfFile(repo));

            var third = commit("third");
            git.tag().setObjectId(third).setName("outside").call();
            assertEquals(third.getName(), versionOfFile(repo), "The tags are read once");

            // The monitor reads the head again as it restarts
            repo.setListener(TagNamesTest::ignore);
            assertEquals("outside", versionOfFile(repo));
            repo.setListener(null);
        }
    }

    /**
     * A version is the commit it names, whatever names were read: a tag made outside OpenL Studio is found before the
     * names are read again, and so is the commit id given out before a tag named the commit.
     */
    @Test
    void aVersionIsFoundWhateverNamesWereRead() throws Exception {
        try (var repo = newRepository()) {
            assertEquals(second.getName(), versionOfFile(repo));

            git.tag().setObjectId(first).setName("outside").call();
            git.tag().setObjectId(second).setName("later").call();

            var outside = repo.checkHistory("file", "outside");
            assertNotNull(outside);
            assertEquals(first.getName(), outside.getVersion(), "The names are not read again");
            assertNotNull(repo.checkHistory("file", second.getName()));
            try (var read = repo.readHistory("file", second.getName())) {
                assertNotNull(read);
            }
            assertEquals(1, repo.listFiles("", second.getName()).size());
            // Only a commit id or a tag names a version
            assertNull(repo.checkHistory("file", "master"));
        }
    }

    private GitRepository newRepository() throws IOException {
        return TestGitUtils.openLocalRepository(local, new File(root, "repositories"));
    }

    private static void ignore() {
        // The changes are not listened to
    }

    private static String versionOfFile(GitRepository repo) throws Exception {
        var file = repo.check("file");
        assertNotNull(file);
        return file.getVersion();
    }

    private RevCommit commit(String message) throws Exception {
        TestGitUtils.writeText(new File(local, "file"), message);
        git.add().addFilepattern(".").call();
        return git.commit().setMessage(message).call();
    }
}
