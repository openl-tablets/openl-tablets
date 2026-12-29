package org.openl.rules.repository.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static org.openl.rules.repository.git.TestGitUtils.commitAndPush;
import static org.openl.rules.repository.git.TestGitUtils.createFileData;
import static org.openl.rules.repository.git.TestGitUtils.createNewFile;
import static org.openl.rules.repository.git.TestGitUtils.writeText;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.transport.RefSpec;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.UserInfo;
import org.openl.util.IOUtils;

/** The local branches follow the branches other users push to the Git server. */
class GitRepositoryFastForwardTest {

    private static final String MASTER = "master";
    private static final String FEATURE = "feature";
    private static final String UNRELATED = "unrelated";

    @TempDir
    private File root;
    /** The clone OpenL Studio works with. */
    @AutoClose
    private Git local;
    /** The clone of another user. */
    @AutoClose
    private Git other;
    private File otherFolder;
    @AutoClose
    private GitRepository repo;

    @BeforeEach
    void setUp() throws IOException, GitAPIException {
        var remoteFolder = new File(root, "remote");
        Git.init().setBare(true).setInitialBranch(MASTER).setDirectory(remoteFolder).call().close();
        var uri = remoteFolder.toURI().toString();
        otherFolder = new File(root, "other");
        other = Git.cloneRepository().setURI(uri).setDirectory(otherFolder).call();
        createNewFile(otherFolder, "changed.txt", "old");
        createNewFile(otherFolder, "deleted.txt", "old");
        commitAndPush(other, MASTER);
        other.branchCreate().setName(UNRELATED).call();
        other.push().add(UNRELATED).call();
        other.checkout().setCreateBranch(true).setName(FEATURE).call();
        createNewFile(otherFolder, "feature.txt", "old");
        commitAndPush(other, FEATURE);

        var repositoriesFolder = new File(root, "repositories");
        var localFolder = new File(repositoriesFolder, "local");
        repo = TestGitUtils.openRepository("design", uri, localFolder, repositoriesFolder.getAbsolutePath(), MASTER,
                true, true);
        local = Git.open(localFolder);
    }

    @Test
    void aBranchFollowsTheServerWithoutACheckout() throws IOException, GitAPIException {
        saveMine("mine");
        var masterTip = tip(MASTER);
        var pushed = changeFeature("new");

        assertEquals(masterTip, repo.getLastRevision());

        assertEquals(pushed, tip(FEATURE));
        assertEquals("new", read(repo.forBranch(FEATURE), "feature.txt"));
        assertEquals(MASTER, local.getRepository().getBranch(), "The work tree stays on its branch");
        assertFalse(new File(workTree(), "feature.txt").exists());
        var reflog = local.reflog().setRef(Constants.R_HEADS + FEATURE).call().iterator().next();
        assertEquals(pushed, reflog.getNewId());
        assertEquals("fast-forward from origin", reflog.getComment());
    }

    @Test
    void aSaveKeepsTheChangesOfAFastForwardedBranch() throws IOException, GitAPIException {
        // The work tree and the index stand on the branch the server moves.
        saveMine("mine");
        var pushed = changeMaster();
        assertEquals(pushed, repo.getLastRevision());

        saveMine("saved");

        var saved = local.getRepository().parseCommit(tip(MASTER));
        assertEquals(1, saved.getParentCount());
        assertEquals(pushed, saved.getParent(0));
        assertEquals("saved", read(repo, "mine.txt"));
        assertEquals("new", read(repo, "changed.txt"));
        assertEquals("new", read(repo, "added.txt"));
        assertNull(repo.check("deleted.txt"));
        assertTrue(local.status().call().isClean());
    }

    @Test
    void aSaveFollowsAFileReplacedByAFolderAndBack() throws IOException, GitAPIException {
        saveMine("1");
        var untracked = createNewFile(workTree(), "untracked.txt", "kept");
        other.checkout().setName(MASTER).call();
        other.pull().call();
        other.rm().addFilepattern("changed.txt").call();
        createNewFile(new File(otherFolder, "changed.txt/in"), "z.txt", "in a folder");
        commitAndPush(other, MASTER);
        repo.getLastRevision();

        saveMine("2");

        assertEquals("2", read(repo, "mine.txt"));
        assertEquals("in a folder", read(repo, "changed.txt/in/z.txt"));

        other.pull().call();
        other.rm().addFilepattern("changed.txt/in/z.txt").call();
        createNewFile(otherFolder, "changed.txt", "a file again");
        commitAndPush(other, MASTER);
        repo.getLastRevision();

        saveMine("3");

        assertEquals("3", read(repo, "mine.txt"));
        assertEquals("a file again", read(repo, "changed.txt"));
        assertTrue(untracked.exists(), "Only the files of the repository are written anew");
    }

    @Test
    void aBranchLeftBehindAFetchedCommitCatchesUp() throws IOException, GitAPIException {
        var pushed = changeMaster();
        local.fetch().call();

        assertEquals(pushed, repo.getLastRevision());

        assertEquals("new", read(repo, "changed.txt"));
    }

    @Test
    void aBranchWithItsOwnCommitsIsNotMoved() throws IOException, GitAPIException {
        local.checkout().setName(FEATURE).call();
        var unpushed = local.commit().setAllowEmpty(true).setMessage("Not pushed").call();
        local.checkout().setName(MASTER).call();
        changeFeature("new");

        repo.getLastRevision();

        assertEquals(unpushed, tip(FEATURE));
    }

    @Test
    void aBranchKnownOnlyOnTheServerDoesNotStopTheOthers() throws IOException, GitAPIException {
        local.branchDelete().setBranchNames(FEATURE).setForce(true).call();
        var feature = changeFeature("new");
        var master = changeMaster();

        assertEquals(master, repo.getLastRevision());

        assertNull(tip(FEATURE));
        assertEquals(feature, repo.forBranch(FEATURE).getLastRevision());
    }

    @Test
    void anOperationOnABranchDeletedOnTheServerLeavesTheOthersReadable() throws IOException, GitAPIException {
        var feature = repo.forBranch(FEATURE);
        other.checkout().setName(MASTER).call();
        other.push().setRefSpecs(new RefSpec(":" + Constants.R_HEADS + FEATURE)).call();
        repo.getLastRevision();

        // Leaves the work tree on the branch that has no commits any more
        assertFalse(feature.delete(createFileData("feature.txt", "old")));

        assertEquals("old", read(repo, "changed.txt"));
        saveMine("mine");
        assertEquals("mine", read(repo, "mine.txt"));
        assertNull(tip(FEATURE));
    }

    @Test
    void savedFilesStayInTheirBranchWhenAnotherOneMovesMeanwhile() throws IOException, GitAPIException {
        // The save fetches this change after the commit of the first file.
        var feature = changeFeature("new");

        saveTwoFiles();

        assertTwoFilesSaved();
        assertEquals(feature, tip(FEATURE));
    }

    @Test
    void savedFilesStayInTheirBranchWhenTheHistoryOfAnotherOneIsRewrittenMeanwhile() throws IOException,
            GitAPIException {
        var rewritten = rewriteFeature();

        saveTwoFiles();

        assertTwoFilesSaved();
        assertEquals(rewritten, tip(FEATURE));
    }

    @Test
    void aSaveThatCannotReturnToItsBranchIsUndone() throws IOException, GitAPIException {
        var rewritten = rewriteFeature();
        var before = tip(MASTER);
        refuseToWriteChangedFile();

        assertThrows(IOException.class, () -> saveMine("mine"));

        assertEquals(before, tip(MASTER));
        assertEquals(rewritten, tip(FEATURE), "The other branch is not reset");
        assertTrue(new File(workTree(), "deleted.txt").exists(), "The files are written anew only when it helps");
    }

    @Test
    void aConflictIsReportedEvenWhenTheBranchCannotBeReturnedTo() throws IOException, GitAPIException {
        other.checkout().setName(MASTER).call();
        createNewFile(otherFolder, "mine.txt", "theirs");
        commitAndPush(other, MASTER);
        rewriteFeature();
        refuseToWriteChangedFile();

        assertThrows(MergeConflictException.class, () -> saveMine("mine"));
    }

    @Test
    void aMergeGoesToItsBranchWhenAnotherOneMovesMeanwhile() throws IOException, GitAPIException {
        // The merge fetches this change before it merges.
        other.checkout().setName(UNRELATED).call();
        createNewFile(otherFolder, "unrelated.txt", "new");
        var unrelated = commitAndPush(other, UNRELATED);

        repo.merge(FEATURE, new UserInfo("jsmith", "jsmith@email", "John Smith"), null);

        assertEquals("old", read(repo, "feature.txt"));
        assertEquals(unrelated, tip(UNRELATED), "The merge leaves the other branch alone");
    }

    /** Rewrites the only commit of the feature branch, which has no changed.txt then. */
    private ObjectId rewriteFeature() throws GitAPIException {
        other.checkout().setName(FEATURE).call();
        other.rm().addFilepattern("changed.txt").call();
        var rewritten = other.commit().setAmend(true).setMessage("Rewritten").call();
        other.push().add(FEATURE).setForce(true).call();
        return rewritten.getId();
    }

    /** Makes every checkout that writes changed.txt fail. */
    private void refuseToWriteChangedFile() throws IOException {
        var repository = local.getRepository();
        var config = repository.getConfig();
        config.setString("filter", "broken", "smudge", "false");
        config.save();
        var info = Files.createDirectories(repository.getDirectory().toPath().resolve("info"));
        Files.writeString(info.resolve("attributes"), "changed.txt filter=broken\n");
    }

    private void saveMine(String text) throws IOException {
        repo.save(createFileData("mine.txt", text), IOUtils.toInputStream(text));
    }

    private void saveTwoFiles() throws IOException {
        repo.save(List.of(new FileItem(createFileData("first.txt", "1"), IOUtils.toInputStream("1")),
                new FileItem(createFileData("second.txt", "2"), IOUtils.toInputStream("2"))));
    }

    private void assertTwoFilesSaved() throws IOException {
        assertEquals("1", read(repo, "first.txt"));
        assertEquals("2", read(repo, "second.txt"));
    }

    private ObjectId changeFeature(String text) throws IOException, GitAPIException {
        other.checkout().setName(FEATURE).call();
        writeText(new File(otherFolder, "feature.txt"), text);
        return commitAndPush(other, FEATURE);
    }

    private ObjectId changeMaster() throws IOException, GitAPIException {
        other.checkout().setName(MASTER).call();
        other.pull().call();
        writeText(new File(otherFolder, "changed.txt"), "new");
        createNewFile(otherFolder, "added.txt", "new");
        other.rm().addFilepattern("deleted.txt").call();
        return commitAndPush(other, MASTER);
    }

    private ObjectId tip(String branch) throws IOException {
        return local.getRepository().resolve(Constants.R_HEADS + branch);
    }

    private File workTree() {
        return local.getRepository().getWorkTree();
    }

    private static String read(GitRepository repository, String path) throws IOException {
        return GitRepositoryTest.readText(repository.read(path));
    }
}
