package org.openl.rules.repository.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static org.openl.rules.repository.git.TestGitUtils.createFileData;
import static org.openl.rules.repository.git.TestGitUtils.createNewFile;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.TreeFormatter;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.rules.repository.api.UserInfo;
import org.openl.util.FileUtils;
import org.openl.util.IOUtils;

class GitRepositoryBranchStatusTest {

    private static final String BASE = "master";
    private static final String BRANCH = "branch1";
    private static final String SAME_TIP_BRANCH = "same-tip";
    private static final String REPO_ID = "design";

    @TempDir
    private static File template;
    @TempDir
    private File root;
    @AutoClose
    private GitRepository repo;

    @BeforeAll
    static void initTemplate() throws GitAPIException, IOException {
        try (var git = Git.init().setInitialBranch(BASE).setDirectory(template).call()) {
            var repository = git.getRepository();
            var parent = repository.getDirectory().getParentFile();
            var config = repository.getConfig();
            config.setBoolean(ConfigConstants.CONFIG_GC_SECTION, null, ConfigConstants.CONFIG_KEY_AUTODETACH, false);
            config.save();
            createNewFile(parent, "file-in-master", "root");
            git.add().addFilepattern(".").call();
            git.commit().setMessage("Initial").setCommitter("user1", "user1@mail.to").call();
            git.branchCreate().setName(BRANCH).call();
        }
    }

    @BeforeEach
    void setUp() throws IOException {
        var remote = new File(root, "remote");
        var repositoriesFolder = new File(root, "repositories");
        var local = new File(repositoriesFolder, "local");
        FileUtils.copy(template, remote);
        repo = createRepository(remote.toURI().toString(), local, repositoriesFolder.getAbsolutePath());
    }

    @Test
    void readsLastCommitForEachBranch() throws IOException {
        var branch = repo.forBranch(BRANCH);
        branch.save(createFileData("rules/project1/file1", "one"), IOUtils.toInputStream("one"));
        branch.save(createFileData("rules/project1/file2", "two"), IOUtils.toInputStream("two"));
        repo.save(createFileData("rules/project1/file3", "three"), IOUtils.toInputStream("three"));
        repo.createRepositoryBranch(SAME_TIP_BRANCH, BASE);

        var statuses = repo.getBranchStatuses(List.of(BRANCH, SAME_TIP_BRANCH, BASE, "missing"));
        // The unresolvable "missing" branch is omitted, the rest carry tip metadata.
        assertEquals(3, statuses.size());
        for (String branchName : List.of(BRANCH, SAME_TIP_BRANCH, BASE)) {
            var status = statuses.get(branchName);
            assertNotNull(status, branchName);
            assertNotNull(status.lastCommitRevision());
            assertNotNull(status.lastCommitAt());
            assertNotNull(status.lastCommitAuthor());
            assertNotNull(status.lastCommitMessage());
        }
    }

    @Test
    void reportsWhichBranchesTheConfigurationProtects() throws IOException {
        repo.createRepositoryBranch(SAME_TIP_BRANCH, BASE);
        repo.setProtectedBranches(BASE, "same-*");

        var statuses = repo.getBranchStatuses(List.of(BASE, BRANCH, SAME_TIP_BRANCH));

        assertTrue(Objects.requireNonNull(statuses.get(BASE)).protectedBranch());
        assertTrue(Objects.requireNonNull(statuses.get(SAME_TIP_BRANCH)).protectedBranch(),
                "A branch matching a configured pattern is protected.");
        assertFalse(Objects.requireNonNull(statuses.get(BRANCH)).protectedBranch());
    }

    @Test
    void resolvesTreeRevisionsAndPreservesMissingAndUnresolvedStates() throws IOException {
        var branch = repo.forBranch(BRANCH);
        branch.save(createFileData("rules/project1/rules.xml", "one"), IOUtils.toInputStream("one"));

        var revisions = repo.getBranchTreeRevisions(List.of(BASE, BRANCH, "missing"), "rules/");

        assertEquals(2, revisions.size());
        var baseRevision = Objects.requireNonNull(revisions.get(BASE));
        var branchRevision = Objects.requireNonNull(revisions.get(BRANCH));
        assertNull(baseRevision.treeRevision(), "The resolved base branch has no rules folder");
        assertNotNull(branchRevision.treeRevision());
        assertTrue(branchRevision.tipAffectsPath());
        assertFalse(revisions.containsKey("missing"), "An unresolved branch must be omitted");
    }

    @Test
    void tellsWhichPathsEachCommitHolds() throws IOException {
        var branch = repo.forBranch(BRANCH);
        branch.save(createFileData("rules/project1/rules.xml", "one"), IOUtils.toInputStream("one"));
        branch.save(createFileData("rules/project1/nested/rules.xml", "two"), IOUtils.toInputStream("two"));
        repo.save(createFileData("rules/project2/rules.xml", "three"), IOUtils.toInputStream("three"));
        var baseTip = tipOf(BASE);
        var branchTip = tipOf(BRANCH);
        var paths = List.of("rules/project1",
                "rules/project1/nested/",
                "rules/project2",
                "rules/project1/rules.xml",
                "rules/absent",
                "file-in-master",
                "");

        var present = repo.getPresentPaths(List.of(baseTip, branchTip), paths);

        assertEquals(Set.of("rules/project2", "file-in-master", ""), present.get(baseTip));
        assertEquals(Set.of("rules/project1",
                        "rules/project1/nested/",
                        "rules/project1/rules.xml",
                        "file-in-master",
                        ""),
                present.get(branchTip),
                "A folder inside another one looked for is found, and a path is told as it was given.");
    }

    @Test
    void tellsThePathsOfAnEarlierCommitAndOmitsWhatNamesNoCommit() throws IOException {
        var branch = repo.forBranch(BRANCH);
        branch.save(createFileData("rules/project1/rules.xml", "one"), IOUtils.toInputStream("one"));
        var before = tipOf(BRANCH);
        branch.delete(createFileData("rules/project1/rules.xml", "two"));
        var after = tipOf(BRANCH);
        var unknown = "0".repeat(40);
        var abbreviated = before.substring(0, 10);

        var present = repo.getPresentPaths(List.of(before, after, unknown, abbreviated, BRANCH, "HEAD"),
                List.of("rules/project1"));

        assertEquals(Set.of("rules/project1"), present.get(before), "The earlier commit still holds the project");
        assertEquals(Set.of(), present.get(after), "The branch tip no longer holds it");
        assertEquals(Set.of(before, after), present.keySet(),
                "An unknown or abbreviated id, a branch name and any other reference name no commit");
        assertTrue(repo.getPresentPaths(List.of(), List.of("rules")).isEmpty());
    }

    @Test
    void tellsWhereTheBranchOfEachCommitPartedFromAnother() throws IOException {
        var initial = tipOf(BASE);
        var branch = repo.forBranch(BRANCH);
        branch.save(createFileData("rules/project1/rules.xml", "one"), IOUtils.toInputStream("one"));
        var branchTip = tipOf(BRANCH);
        repo.save(createFileData("rules/project2/rules.xml", "two"), IOUtils.toInputStream("two"));
        var baseTip = tipOf(BASE);
        var unknown = "0".repeat(40);

        var forkPoints = repo.getForkPoints(List.of(branchTip, baseTip, initial, unknown, BRANCH), baseTip);

        assertEquals(initial, forkPoints.get(branchTip), "A branch parted where it was created");
        assertEquals(baseTip, forkPoints.get(baseTip), "A commit parted from itself at itself");
        assertEquals(initial, forkPoints.get(initial), "A commit the other one was made on parted at itself");
        assertEquals(Set.of(branchTip, baseTip, initial), forkPoints.keySet(),
                "An unknown id and a branch name name no commit");
        assertThrows(IOException.class,
                () -> repo.getForkPoints(List.of(branchTip), unknown),
                "Without the commit to compare with, no commit can be told to share nothing with it");
        assertTrue(repo.getForkPoints(List.of(), baseTip).isEmpty());
    }

    @Test
    void keepsWhereABranchWasCreatedOnceItMergesTheBaseIn() throws IOException {
        var initial = tipOf(BASE);
        var branch = repo.forBranch(BRANCH);
        branch.save(createFileData("rules/project1/rules.xml", "one"), IOUtils.toInputStream("one"));
        repo.save(createFileData("rules/project2/rules.xml", "two"), IOUtils.toInputStream("two"));
        branch.merge(BASE, new UserInfo("jsmith", "jsmith@email", "John Smith"), null);
        var branchTip = tipOf(BRANCH);

        var forkPoints = repo.getForkPoints(List.of(branchTip), tipOf(BASE));

        assertEquals(initial, forkPoints.get(branchTip),
                """
                Merging the base in leaves the branch parted where it was created, though both now share a later \
                commit""");
    }

    @Test
    void tellsTheMergedTipAsWhereABranchMergedIntoTheBaseParted() throws IOException {
        var branch = repo.forBranch(BRANCH);
        branch.save(createFileData("rules/project1/rules.xml", "one"), IOUtils.toInputStream("one"));
        var branchTip = tipOf(BRANCH);
        repo.save(createFileData("rules/project2/rules.xml", "two"), IOUtils.toInputStream("two"));
        repo.merge(BRANCH, new UserInfo("jsmith", "jsmith@email", "John Smith"), null);
        repo.delete(createFileData("rules/project1/rules.xml", "three"));

        var forkPoints = repo.getForkPoints(List.of(branchTip), tipOf(BASE));

        assertEquals(branchTip, forkPoints.get(branchTip),
                "Once merged, the branch parted at its own tip, which the later changes of the base do not move");
    }

    /**
     * The base went {@code root -> shared -> later commits}, the branch was created from {@code shared} and merged a
     * feature created from {@code root}. Only the later commits of the base are older than {@code root} by their time.
     * A walk by the commit times fails differently on a few later commits and on many.
     */
    @ParameterizedTest
    @ValueSource(ints = {2, 20})
    void tellsWhereABranchPartedWhenTheCommitTimesOfTheBaseGoBack(int laterCommits) throws IOException {
        try (var git = Git.open(new File(root, "repositories/local"));
             var inserter = git.getRepository().newObjectInserter()) {
            var rootCommit = commitAt(inserter, 100);
            var shared = commitAt(inserter, 1000, rootCommit);
            var baseTip = shared;
            for (var i = 0; i < laterCommits; i++) {
                baseTip = commitAt(inserter, 50 - i, baseTip);
            }
            var feature = rootCommit;
            for (var i = 0; i < 5; i++) {
                feature = commitAt(inserter, 500 + i, feature);
            }
            var branchTip = commitAt(inserter, 2000, shared, feature);
            inserter.flush();

            var forkPoints = repo.getForkPoints(List.of(branchTip.name(), feature.name()), baseTip.name());

            assertEquals(Map.of(branchTip.name(), shared.name(), feature.name(), rootCommit.name()), forkPoints,
                    "Where a branch parted is told by the parents of the commits, not by their times");
        }
    }

    /** Adds a commit made at the given second, which no branch names. */
    private static ObjectId commitAt(ObjectInserter inserter, long second, ObjectId... parents) throws IOException {
        var author = new PersonIdent("user1", "user1@mail.to", Instant.ofEpochSecond(second), ZoneOffset.UTC);
        var commit = new CommitBuilder();
        commit.setTreeId(inserter.insert(new TreeFormatter()));
        commit.setParentIds(parents);
        commit.setAuthor(author);
        commit.setCommitter(author);
        commit.setMessage("Commit at " + second);
        return inserter.insert(commit);
    }

    @Test
    void omitsOnlyTheCommitWhoseHistoryCannotBeRead() throws IOException {
        var initial = tipOf(BASE);
        var branch = repo.forBranch(BRANCH);
        branch.save(createFileData("rules/project1/rules.xml", "one"), IOUtils.toInputStream("one"));
        var lost = tipOf(BRANCH);
        branch.save(createFileData("rules/project1/rules.xml", "two"), IOUtils.toInputStream("two"));
        var branchTip = tipOf(BRANCH);
        repo.save(createFileData("rules/project2/rules.xml", "three"), IOUtils.toInputStream("three"));
        var baseTip = tipOf(BASE);
        Files.delete(looseObject(lost));

        assertEquals(Map.of(initial, initial), repo.getForkPoints(List.of(branchTip, initial), baseTip),
                "A history that cannot be read keeps no other commit from its fork point");
        assertThrows(IOException.class,
                () -> repo.getForkPoints(List.of(initial), branchTip),
                "Without the whole history to compare with, no fork point can be told");
    }

    /** The file of the local repository that holds the object while it is not packed. */
    private Path looseObject(String id) throws IOException {
        var name = Path.of(id.substring(0, 2), id.substring(2));
        try (var files = Files.walk(new File(root, "repositories/local").toPath())) {
            return files.filter(file -> file.endsWith(name)).findFirst().orElseThrow();
        }
    }

    private String tipOf(String branch) throws IOException {
        return Objects.requireNonNull(repo.getBranchStatuses(List.of(branch)).get(branch)).lastCommitRevision();
    }

    @Test
    void keepsTreeRevisionWhenCommitChangesOutsideDiscoveryPath() throws IOException {
        var branch = repo.forBranch(BRANCH);
        branch.save(createFileData("rules/project1/rules.xml", "one"), IOUtils.toInputStream("one"));
        var before = Objects.requireNonNull(repo.getBranchTreeRevisions(List.of(BRANCH), "rules").get(BRANCH));

        branch.save(createFileData("outside.txt", "two"), IOUtils.toInputStream("two"));
        var after = Objects.requireNonNull(repo.getBranchTreeRevisions(List.of(BRANCH), "rules").get(BRANCH));

        assertNotEquals(before.branchRevision(), after.branchRevision());
        assertEquals(before.treeRevision(), after.treeRevision());
        assertFalse(after.tipAffectsPath());
    }

    @Test
    void createsAndDeletesRepositoryBranchWithoutProjectMetadata() throws IOException {
        var newBranch = "repository-only";

        repo.createRepositoryBranch(newBranch, BASE);

        assertTrue(repo.listBranches().contains(newBranch));
        assertEquals(Set.of(BASE, BRANCH, newBranch), Set.copyOf(repo.listBranches()));
        repo.deleteRepositoryBranch(newBranch);
        assertFalse(repo.listBranches().contains(newBranch));
    }

    @Test
    void rejectsBaseBranchDeletionRegardlessOfCasing() {
        assertThrows(IOException.class, () -> repo.deleteRepositoryBranch(BASE.toUpperCase(Locale.ROOT)));
    }

    private GitRepository createRepository(String remoteUri, File local, String repositoriesFolder) throws IOException {
        var newRepo = new GitRepository();
        newRepo.setId(REPO_ID);
        newRepo.setUri(remoteUri);
        newRepo.setLocalRepositoriesFolder(repositoriesFolder);
        newRepo.initialize(TestGitUtils.mockGitRootFactory(REPO_ID, remoteUri, local, repositoriesFolder, true, true));
        return newRepo;
    }
}
