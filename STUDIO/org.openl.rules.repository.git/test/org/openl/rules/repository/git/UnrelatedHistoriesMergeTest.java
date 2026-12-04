package org.openl.rules.repository.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.File;
import java.util.List;

import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.repository.api.UserInfo;

/**
 * A merge of branches whose histories have no commit in common.
 */
class UnrelatedHistoriesMergeTest {

    @TempDir
    private File root;
    @AutoClose
    private Git git;

    private File local;

    @BeforeEach
    void setUp() throws Exception {
        local = new File(root, "repository");
        git = Git.init().setDirectory(local).setInitialBranch("master").call();
        commit("master");
        git.checkout().setOrphan(true).setName("unrelated").call();
        commit("unrelated");
        git.checkout().setName("master").call();
    }

    /**
     * Branches of unrelated histories that change one file alike conflict with no commit in common.
     */
    @Test
    void aConflictOfUnrelatedHistoriesHasNoBase() throws Exception {
        try (var repo = TestGitUtils.openLocalRepository(local, new File(root, "repositories"))) {
            var author = new UserInfo("jsmith", "jsmith@example.com", "John Smith");

            var conflict = assertThrows(MergeConflictException.class, () -> repo.merge("unrelated", author, null));

            assertNull(conflict.getDetails().baseCommit());
            assertEquals(List.of("file"), List.copyOf(conflict.getDetails().getConflictedFiles()));
        }
    }

    private void commit(String message) throws Exception {
        TestGitUtils.writeText(new File(local, "file"), message);
        git.add().addFilepattern(".").call();
        git.commit().setMessage(message).call();
    }
}
