package org.openl.rules.repository.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static org.openl.rules.repository.git.TestGitUtils.createFileData;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Function;

import org.eclipse.jgit.lib.Constants;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.FileChange;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.api.UserInfo;
import org.openl.util.IOUtils;

/**
 * A revision tells the files under a folder it changed, the way Git shows a commit: against the commit it was made
 * on, or against an earlier revision asked for. Two revisions tell the revision their histories parted at.
 */
class GitRevisionChangesTest {

    private static final String REPO_ID = "design";
    private static final String PROJECT = "rules/project1";

    @TempDir
    private File root;
    @TempDir
    private Path localRepositoriesFolder;
    @AutoClose
    private GitRepository repo;

    @BeforeEach
    void setUp() throws IOException {
        var local = new File(root, "design-repository");
        repo = TestGitUtils.openRepository(REPO_ID, local.getAbsolutePath(), local,
                localRepositoriesFolder.toFile().getAbsolutePath(), null, false, true);
    }

    @Test
    void theFirstRevisionAddsEveryFileOfTheFolder() throws IOException {
        write(repo, PROJECT + "/rules.xml", "<project/>");
        var first = head();

        var changes = repo.listChanges(PROJECT, null, first);

        assertNull(changes.from());
        // The revision is told as the history lists it.
        assertEquals(first, changes.to().getVersion());
        assertEquals("Comment for " + PROJECT + "/rules.xml", changes.to().getComment());
        assertEquals("John Smith", changes.to().getAuthor().getName());
        assertEquals(List.of(new FileChange(PROJECT + "/rules.xml", FileChange.Kind.ADDED)), changes.changes());
    }

    @Test
    void aRevisionIsComparedWithTheOneItWasMadeOnWithinTheFolder() throws IOException {
        write(repo, PROJECT + "/Rules.xlsx", "one");
        write(repo, PROJECT + "/old.txt", "old");
        var before = head();
        // The whole folder is saved at once, so the file it no longer holds is deleted.
        var folder = createFileData(PROJECT, "");
        repo.save(folder,
                List.of(new FileItem(PROJECT + "/Rules.xlsx", IOUtils.toInputStream("two")),
                        new FileItem(PROJECT + "/folder/new.txt", IOUtils.toInputStream("new"))),
                ChangesetType.FULL);
        var after = head();

        var changes = repo.listChanges(PROJECT, null, after);

        assertEquals(before, changes.from().getVersion());
        assertEquals(after, changes.to().getVersion());
        assertEquals(List.of(new FileChange(PROJECT + "/Rules.xlsx", FileChange.Kind.MODIFIED),
                new FileChange(PROJECT + "/folder/new.txt", FileChange.Kind.ADDED),
                new FileChange(PROJECT + "/old.txt", FileChange.Kind.DELETED)), changes.changes());
    }

    @Test
    void twoRevisionsTellTheNetDifferenceBetweenThem() throws IOException {
        write(repo, PROJECT + "/a.txt", "1");
        var first = head();
        write(repo, PROJECT + "/a.txt", "2");
        write(repo, PROJECT + "/b.txt", "added");
        write(repo, "rules/project11/other.txt", "another folder whose name starts like the project's");
        write(repo, PROJECT + "/a.txt", "1");
        var last = head();

        var changes = repo.listChanges(PROJECT, first, last);

        assertEquals(first, changes.from().getVersion());
        // a.txt was changed and changed back, and project11 is another folder: the added file is the difference.
        assertEquals(List.of(new FileChange(PROJECT + "/b.txt", FileChange.Kind.ADDED)), changes.changes());
    }

    @Test
    void aMergeTellsWhatItBroughtIntoTheBranch() throws IOException {
        write(repo, PROJECT + "/a.txt", "base");
        repo.createRepositoryBranch("feature", repo.getBranch());
        write(repo, PROJECT + "/main.txt", "made on the branch merged into");
        var beforeMerge = head();
        write(repo.forBranch("feature"), PROJECT + "/feature.txt", "made on the feature branch");
        repo.merge("feature", new UserInfo("admin", "admin@email", "Admin"), null);
        var merge = head();

        var changes = repo.listChanges(PROJECT, null, merge);

        assertEquals(beforeMerge, changes.from().getVersion());
        assertEquals(List.of(new FileChange(PROJECT + "/feature.txt", FileChange.Kind.ADDED)), changes.changes());
    }

    @Test
    void anUnknownRevisionCannotBeTold() throws IOException {
        write(repo, PROJECT + "/a.txt", "1");

        assertThrows(FileNotFoundException.class,
                () -> repo.listChanges(PROJECT, null, "0123456789abcdef0123456789abcdef01234567"));
        assertThrows(FileNotFoundException.class, () -> repo.listChanges(PROJECT, "no-such-revision", head()));
    }

    @Test
    void twoBranchesPartedAtTheRevisionBothWereMadeOn() throws IOException {
        write(repo, PROJECT + "/a.txt", "base");
        var parted = head();
        repo.createRepositoryBranch("feature", repo.getBranch());
        write(repo, PROJECT + "/main.txt", "made on the main branch");
        var main = head();
        write(repo.forBranch("feature"), PROJECT + "/feature.txt", "made on the feature branch");
        var feature = head("feature");

        var common = repo.findCommonRevision(PROJECT, main, feature);

        // The revision is told as the history lists it.
        assertEquals(parted, common.getVersion());
        assertEquals("Comment for " + PROJECT + "/a.txt", common.getComment());
        assertEquals(parted, repo.findCommonRevision(PROJECT, feature, main).getVersion());
    }

    @Test
    void aRevisionMadeOnAnotherOnePartedAtThatOne() throws IOException {
        write(repo, PROJECT + "/a.txt", "1");
        var first = head();
        write(repo, PROJECT + "/a.txt", "2");
        var second = head();

        assertEquals(first, repo.findCommonRevision(PROJECT, first, second).getVersion());
        assertEquals(first, repo.findCommonRevision(PROJECT, second, first).getVersion());
        assertEquals(second, repo.findCommonRevision(PROJECT, second, second).getVersion());
        // A branch named twice is the last revision of the branch, told by its id.
        assertEquals(second, repo.findCommonRevision(PROJECT, repo.getBranch(), repo.getBranch()).getVersion());
    }

    @Test
    void anUnknownRevisionHasNoCommonRevision() throws IOException {
        write(repo, PROJECT + "/a.txt", "1");

        assertThrows(FileNotFoundException.class, () -> repo.findCommonRevision(PROJECT, head(), "no-such-revision"));
    }

    @Test
    void aChangeThatWasRevertedIsANewRevision() throws IOException {
        write(repo, PROJECT + "/a.txt", "1");
        var known = head();
        write(repo, "rules/project2/a.txt", "1");
        var other = head();

        assertEquals(List.of(), newRevisions(PROJECT, List.of(known), known));
        assertEquals(List.of(), newRevisions(PROJECT, List.of(known), other));
        assertEquals(List.of(other), newRevisions("rules/project2", List.of(known), other));

        write(repo, PROJECT + "/a.txt", "2");
        var changed = head();
        write(repo, PROJECT + "/a.txt", "1");
        assertEquals(List.of(changed, head()), newRevisions(PROJECT, List.of(other), head()));
    }

    /** The head changes another project, so the history of the project lists it only as a technical revision. */
    @Test
    void withNothingKnownTheNewRevisionsAreTheHistory() throws IOException {
        write(repo, PROJECT + "/a.txt", "1");
        repo.delete(createFileData(PROJECT + "/a.txt", "the last file"));
        write(repo, PROJECT + "/a.txt", "2");
        write(repo, "rules/project2/a.txt", "1");

        var history = repo.listHistory(PROJECT);
        assertTrue(history.removeLast().isTechnicalRevision());
        var revisions = repo.listNewRevisions(PROJECT, List.of(), head());

        assertEquals(3, revisions.size());
        assertEquals(List.of(false, true, false), revisions.stream().map(FileData::isDeleted).toList());
        for (var told : List.<Function<FileData, Object>>of(FileData::getVersion,
                FileData::isDeleted,
                FileData::isTechnicalRevision,
                FileData::getComment,
                FileData::getAuthor,
                FileData::getModifiedAt)) {
            assertEquals(history.stream().map(told).toList(), revisions.stream().map(told).toList());
        }
    }

    @Test
    void aChangeOfOnlyTheProtectedFilesIsNoNewRevision() throws IOException {
        repo.setProtectedFiles("pom.xml");
        write(repo, PROJECT + "/a.txt", "1");
        var known = head();
        write(repo, PROJECT + "/pom.xml", "<project/>");

        assertEquals(List.of(), newRevisions(PROJECT, List.of(known), head()));
    }

    @Test
    void aBranchHasTheRevisionsThatNoKnownHistoryHas() throws IOException {
        write(repo, PROJECT + "/a.txt", "base");
        repo.createRepositoryBranch("feature", repo.getBranch());
        var parted = head();
        write(repo, PROJECT + "/main.txt", "made on the main branch");
        var main = head();

        assertEquals(List.of(), newRevisions(PROJECT, List.of(main), parted));

        write(repo.forBranch("feature"), PROJECT + "/feature.txt", "made on the feature branch");
        var feature = head("feature");
        assertEquals(List.of(feature), newRevisions(PROJECT, List.of(main), feature));

        write(repo, "rules/project2/a.txt", "1");
        repo.merge("feature", new UserInfo("admin", "admin@email", "Admin"), null);
        assertEquals(List.of(feature, head()), newRevisions(PROJECT, List.of(main), head()));
    }

    /** A branch that was overwritten leaves its old head out of the repository. */
    @Test
    void aKnownRevisionThatTheRepositoryLostLeavesNothingOut() throws IOException {
        write(repo, PROJECT + "/a.txt", "1");
        var lost = "0123456789abcdef0123456789abcdef01234567";

        assertEquals(List.of(head()), newRevisions(PROJECT, List.of(lost), head()));
        assertEquals(List.of(), newRevisions(PROJECT, List.of(lost, head()), head()));
        assertThrows(FileNotFoundException.class, () -> repo.listNewRevisions(PROJECT, List.of(head()), lost));
    }

    private List<String> newRevisions(String path, List<String> known, String revision) throws IOException {
        return repo.listNewRevisions(path, known, revision).stream().map(FileData::getVersion).toList();
    }

    private String head() throws IOException {
        return head(repo.getBranch());
    }

    private String head(String branch) throws IOException {
        try (var git = repo.getClosableGit()) {
            return git.getRepository().resolve(Constants.R_HEADS + branch).getName();
        }
    }

    private static void write(Repository repository, String path, String text) throws IOException {
        repository.save(createFileData(path, text), IOUtils.toInputStream(text));
    }
}
