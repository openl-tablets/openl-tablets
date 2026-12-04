package org.openl.rules.repository.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.io.File;
import java.io.IOException;
import java.nio.channels.ClosedByInterruptException;
import java.nio.file.Files;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.revwalk.RevCommit;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FirstCommitsTest {

    @TempDir
    private File root;
    @AutoClose
    private Git git;
    @AutoClose
    private GitRepository repo;

    private File local;
    private RevCommit created;
    private RevCommit changedA;
    private RevCommit changedB;
    private RevCommit changedD;
    private ObjectId head;

    /**
     * Creates the folders {@code a}, {@code b}, {@code c}, {@code c/x} and {@code d}, changes {@code a}, changes
     * {@code b} on a feature branch and {@code d} on {@code master}, and merges the feature into {@code master}.
     */
    @BeforeEach
    void setUp() throws Exception {
        local = new File(root, "repository");
        git = Git.init().setDirectory(local).setInitialBranch("master").call();
        created = commit("created", "a/file", "b/file", "c/file", "c/x/file", "d/file");
        changedA = commit("changed a", "a/file");
        git.branchCreate().setName("feature").call();
        git.checkout().setName("feature").call();
        changedB = commit("changed b", "b/file");
        git.checkout().setName("master").call();
        changedD = commit("changed d", "d/file");
        var merge = git.merge().include(git.getRepository().resolve("feature")).setMessage("Merge feature").call();
        head = merge.getNewHead();

        repo = TestGitUtils.openLocalRepository(local, new File(root, "repositories"));
    }

    @Test
    void findsTheLatestChangeOfEveryPathInOneWalk() throws Exception {
        var commits = new FirstCommits(repo, head, "a");
        for (var path : List.of("b", "c", "c/x", "d", "d/", "absent")) {
            assertTrue(commits.join(head, path));
        }

        assertEquals(changedA, idOf(commits, "a"));
        // The merge keeps the folder of the feature, so the feature commit is its latest change
        assertEquals(changedB, idOf(commits, "b"));
        // A folder and a folder inside it are weighed apart
        assertEquals(created, idOf(commits, "c"));
        assertEquals(created, idOf(commits, "c/x"));
        assertEquals(changedD, idOf(commits, "d"));
        assertEquals(changedD, idOf(commits, "d/"));
        assertNull(commits.of(git, "absent"));
    }

    @Test
    void findsWhatAWalkOfOnePathFinds() throws Exception {
        var commits = new FirstCommits(repo, head, "a");
        commits.join(head, "b");
        commits.join(head, "c/x");

        for (var path : List.of("a", "b", "c/x")) {
            assertEquals(repo.findFirstCommit(git, head, path), idOf(commits, path));
        }
    }

    @Test
    void aPathJoinsOnlyTheWalkFromItsCommitBeforeTheWalkStarts() throws Exception {
        var commits = new FirstCommits(repo, head, "a");

        assertFalse(commits.join(changedA, "b"), "A path read from another commit has another history");
        assertTrue(commits.join(head, "b"));
        assertNotNull(commits.of(git, "a"));
        assertFalse(commits.join(head, "c"), "The walk has found the revisions already");
        assertEquals(changedB, idOf(commits, "b"));
    }

    @Test
    void eachPathWalksAloneWhenTheWalkForAllFails() throws Exception {
        var failing = spy(repo);
        doThrow(new IOException("A pack cannot be read."))
                .when(failing)
                .findFirstCommits(any(), anySet(), any(), any());
        var commits = new FirstCommits(failing, head, "a");
        commits.join(head, "b");
        commits.join(head, "c");

        assertEquals(changedA, idOf(commits, "a"));
        assertEquals(changedB, idOf(commits, "b"));
        assertEquals(created, idOf(commits, "c"));
        // The walk for all of them is not repeated for every path
        verify(failing, times(1)).findFirstCommits(any(), anySet(), any(), any());
    }

    /**
     * A walk ended by an error keeps nothing it read: the next question walks those commits again and finds what the
     * failed walk had found.
     */
    @Test
    void aWalkEndedByAnErrorIsWalkedAgain() throws Exception {
        var changedC = commitDaysLater(1, "changed c", "c/file");
        var changedE = commitDaysLater(2, "changed e", "e/file");
        var top = commitDaysLater(3, "changed a again", "a/file");
        var walking = spy(repo);
        doAnswer(invocation -> {
            invocation.callRealMethod();
            throw new StackOverflowError("A merge too deep.");
        }).doCallRealMethod().when(walking).findFirstCommits(any(), anySet(), any(), any());
        var commits = new FirstCommits(walking, top, "a");
        commits.join(top, "c");
        commits.join(top, "e");

        assertThrows(StackOverflowError.class, () -> commits.of(git, "e"));

        assertEquals(changedE, idOf(commits, "e"));
        assertEquals(top, idOf(commits, "a"));
        assertEquals(changedC, idOf(commits, "c"));
    }

    /**
     * A walk the thread is interrupted in tells it, and the next question goes on with the walk for all the paths
     * rather than walking for each path alone.
     */
    @Test
    void anInterruptedWalkGoesOnAtTheNextQuestion() throws Exception {
        var walking = spy(repo);
        doThrow(new ClosedByInterruptException()).doCallRealMethod()
                .when(walking)
                .findFirstCommits(any(), anySet(), any(), any());
        var commits = new FirstCommits(walking, head, "a");
        commits.join(head, "b");

        assertThrows(ClosedByInterruptException.class, () -> commits.of(git, "a"));

        assertEquals(changedA, idOf(commits, "a"));
        assertEquals(changedB, idOf(commits, "b"));
        verify(walking, never()).findFirstCommit(any(), any(), any());
    }

    /**
     * The walk stops at the path asked for: a commit older than it is never read, though another path of the walk is
     * changed there.
     */
    @Test
    void theWalkGoesNoDeeperThanThePathAskedFor() throws Exception {
        var deep = commitDaysLater(1, "changed c", "c/file");
        // A walk reads a few commits ahead of the one it weighs
        for (var day = 2; day < 6; day++) {
            commitDaysLater(day, "changed e on day " + day, "e/file");
        }
        var top = commitDaysLater(6, "changed a again", "a/file");
        deleteObject(deep);
        var walking = spy(repo);
        var commits = new FirstCommits(walking, top, "a");
        commits.join(top, "c");

        assertEquals(top, idOf(commits, "a"));
        verify(walking, never()).findFirstCommit(any(), any(), any());
    }

    /**
     * A path found on the way to another is answered without a walk; a path older than all found so far goes on from
     * where the walk stopped.
     */
    @Test
    void theWalkGoesOnFromWhereItStopped() throws Exception {
        var changedC = commitDaysLater(1, "changed c", "c/file");
        var changedE = commitDaysLater(2, "changed e", "e/file");
        var top = commitDaysLater(3, "changed a again", "a/file");
        var walking = spy(repo);
        var commits = new FirstCommits(walking, top, "a");
        for (var path : List.of("b", "c", "e", "absent")) {
            commits.join(top, path);
        }

        assertEquals(changedE, idOf(commits, "e"));
        assertEquals(top, idOf(commits, "a"));
        verify(walking, times(1)).findFirstCommits(any(), anySet(), any(), any());

        assertEquals(changedC, idOf(commits, "c"));
        assertEquals(changedB, idOf(commits, "b"));
        verify(walking, times(3)).findFirstCommits(any(), anySet(), any(), any());

        // A path no commit changes ends the history, and nothing is left to walk for
        assertNull(commits.of(git, "absent"));
        assertNull(commits.of(git, "absent"));
        verify(walking, times(4)).findFirstCommits(any(), anySet(), any(), any());
        verify(walking, never()).findFirstCommit(any(), any(), any());
    }

    /**
     * A file of a listing is not deleted, and tells so without walking the history for its latest change.
     */
    @Test
    void aListedFileTellsItIsNotDeletedWithoutItsHistory() throws Exception {
        var walking = spy(repo);
        var files = walking.list("a/");

        assertEquals(1, files.size());
        assertFalse(files.getFirst().isDeleted());
        verify(walking, never()).findFirstCommits(any(), anySet(), any(), any());
        verify(walking, never()).findFirstCommit(any(), any(), any());
    }

    /**
     * A folder of a listing tells its version, the head of the branch, without walking the history for its latest
     * change; its latest change is found once asked for.
     */
    @Test
    void aListedFolderTellsItsVersionWithoutItsHistory() throws Exception {
        var walking = spy(repo);
        var folders = walking.listFolders("");

        for (var folder : folders) {
            assertEquals(head.getName(), folder.getVersion());
        }
        verify(walking, never()).findFirstCommits(any(), anySet(), any(), any());
        verify(walking, never()).findFirstCommit(any(), any(), any());

        var a = folders.stream().filter(folder -> "a".equals(folder.getName())).findFirst().orElseThrow();
        assertEquals(changedA.getFullMessage(), a.getComment());
        assertEquals(head.getName(), a.getVersion());
    }

    /**
     * A version set to a folder stays, though its history cannot be read.
     */
    @Test
    void aVersionSetToAFolderStays() throws Exception {
        var walking = spy(repo);
        var unreadable = new IOException("A pack cannot be read.");
        doThrow(unreadable).when(walking).findFirstCommits(any(), anySet(), any(), any());
        doThrow(unreadable).when(walking).findFirstCommit(any(), any(), any());
        var folder = walking.listFolders("").getFirst();

        folder.setVersion("Rules_7");

        assertEquals("Rules_7", folder.getVersion());
    }

    /**
     * A folder whose version cannot be read from its tags does not walk its history for it: the history would read
     * the version from the same commit.
     */
    @Test
    void aFolderWhoseTagsCannotBeReadDoesNotWalkItsHistory() throws Exception {
        var walking = spy(repo);
        doThrow(new IOException("The tags cannot be read.")).when(walking).versionOf(any(), any());
        var folder = walking.listFolders("").getFirst();

        assertNull(folder.getVersion());
        verify(walking, never()).findFirstCommits(any(), anySet(), any(), any());
        verify(walking, never()).findFirstCommit(any(), any(), any());
    }

    /**
     * A folder stands on the head of the branch it is read from, and tells its latest change: a folder read after the
     * walk finds its own.
     */
    @Test
    void aFolderReadAfterTheWalkFindsItsOwnLatestChange() throws Exception {
        var a = repo.check("a");
        var b = repo.check("b");
        assertNotNull(a);
        assertNotNull(b);
        assertEquals(changedA.getFullMessage(), a.getComment());
        assertEquals(head.getName(), a.getVersion());

        var changedAgain = commit("changed a again", "a/file");
        var again = repo.check("a");
        var c = repo.check("c");

        assertNotNull(again);
        assertNotNull(c);
        assertEquals(changedAgain.getFullMessage(), again.getComment());
        assertEquals(changedAgain.getName(), again.getVersion());
        assertEquals(created.getFullMessage(), c.getComment());
        assertEquals(changedAgain.getName(), c.getVersion());
        assertEquals(changedB.getFullMessage(), b.getComment());
        assertEquals(changedA.getFullMessage(), a.getComment());
        assertEquals(head.getName(), a.getVersion());
    }

    /** Every folder of a listing stands on the head of the branch and tells its own latest change. */
    @Test
    void foldersOfAListingTellTheirLatestChanges() throws Exception {
        var folders = repo.listFolders("")
                .stream()
                .map(folder -> folder.getName() + " " + folder.getComment() + " " + folder.getVersion())
                .sorted()
                .toList();

        assertEquals(List.of("a " + changedA.getFullMessage() + " " + head.getName(),
                "b " + changedB.getFullMessage() + " " + head.getName(),
                "c " + created.getFullMessage() + " " + head.getName(),
                "d " + changedD.getFullMessage() + " " + head.getName()), folders);
    }

    private ObjectId idOf(FirstCommits commits, String path) throws Exception {
        var revision = commits.of(git, path);
        assertNotNull(revision, path);
        return revision.id();
    }

    private RevCommit commit(String message, String... files) throws Exception {
        stage(message, files);
        return git.commit().setMessage(message).call();
    }

    /**
     * Commits the files the given number of days after the merge. Commits of different seconds keep a walk from
     * reading ahead a whole run of commits.
     */
    private RevCommit commitDaysLater(int days, String message, String... files) throws Exception {
        stage(message, files);
        var when = Instant.ofEpochSecond(changedD.getCommitTime()).plus(days, ChronoUnit.DAYS);
        var ident = new PersonIdent("John Smith", "john@example.com", when, ZoneOffset.UTC);
        return git.commit().setMessage(message).setAuthor(ident).setCommitter(ident).call();
    }

    /**
     * Writes the message into the files and stages them.
     */
    private void stage(String message, String... files) throws Exception {
        for (var file : files) {
            var target = new File(local, file);
            target.getParentFile().mkdirs();
            TestGitUtils.writeText(target, message);
        }
        git.add().addFilepattern(".").call();
    }

    /**
     * Deletes the loose object of the commit, so that a walk reading it fails.
     */
    private void deleteObject(ObjectId commit) throws IOException {
        var name = commit.getName();
        var objects = git.getRepository().getDirectory().toPath().resolve("objects");
        Files.delete(objects.resolve(name.substring(0, 2)).resolve(name.substring(2)));
    }
}
