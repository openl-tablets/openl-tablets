package org.openl.rules.repository.git;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.ObjectId;
import org.jspecify.annotations.Nullable;

import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.UserInfo;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class TestGitUtils {

    static FileData createFileData(String path, String text) {
        return createFileData(path, text, "Comment for " + path);
    }

    static FileData createFileData(String path, String text, String comment) {
        var fileData = new FileData();
        fileData.setName(path);
        fileData.setSize(text.length());
        fileData.setComment(comment);
        fileData.setAuthor(new UserInfo("jsmith", "jsmith@email", "John Smith"));
        return fileData;
    }

    /** The revisions of a history that change what it is of: the technical ones, such as a head left alone, aside. */
    static List<FileData> changes(List<FileData> history) {
        return history.stream().filter(data -> !data.isTechnicalRevision()).toList();
    }

    /** The comments of a history, a technical revision marked so. */
    static List<String> labelled(List<FileData> history) {
        return history.stream()
                .map(data -> data.getComment() + (data.isTechnicalRevision() ? " (technical)" : ""))
                .toList();
    }

    static File createNewFile(File parent, String fileName, String text) throws IOException {
        if (!parent.mkdirs() && !parent.exists()) {
            throw new IOException("Could not create folder " + parent);
        }
        var file = new File(parent, fileName);
        if (!file.createNewFile()) {
            throw new IOException("Could not create file " + file.getAbsolutePath());
        }
        writeText(file, text);
        return file;
    }

    static void writeText(File file, String text) throws FileNotFoundException, UnsupportedEncodingException {
        try (var writer = new PrintWriter(file, StandardCharsets.UTF_8.displayName())) {
            writer.append(text);
        }
    }

    /** Commits all new and changed files of the clone and pushes the branch. */
    static ObjectId commitAndPush(Git git, String branch) throws GitAPIException {
        git.add().addFilepattern(".").call();
        var commit = git.commit().setMessage("Change of " + branch).setCommitter("User 1", "user1@email.to").call();
        git.push().add(branch).call();
        return commit.getId();
    }

    static void assertContains(List<FileData> files, String fileName) {
        var contains = false;
        for (FileData file : files) {
            if (fileName.equals(file.getName())) {
                contains = true;
                break;
            }
        }

        assertTrue(contains, "Files list does not contain the file '" + fileName + "'");
    }

    /**
     * A new local Git repository that ignores the given paths.
     *
     * @param local                   the folder of the repository
     * @param localRepositoriesFolder the folder of the local copies of the repositories
     * @param ignoredPaths            the ignored paths, see {@link GitRepository#setIgnoredPaths(String)}
     */
    static GitRepository createLocalRepository(File local,
                                               File localRepositoriesFolder,
                                               String ignoredPaths) throws IOException {
        var repo = new GitRepository();
        repo.setId("design");
        var uri = local.getAbsolutePath();
        repo.setUri(uri);
        var repositoriesFolder = localRepositoriesFolder.getAbsolutePath();
        repo.setLocalRepositoriesFolder(repositoriesFolder);
        repo.setGcAutoDetach(false);
        repo.setIgnoredPaths(ignoredPaths);
        repo.initialize(mockGitRootFactory("design", uri, local, repositoriesFolder, false, true));
        return repo;
    }

    /**
     * The local Git repository already in the folder, as it holds its commits.
     *
     * @param local                   the folder of the repository
     * @param localRepositoriesFolder the folder of the local copies of the repositories
     */
    static GitRepository openLocalRepository(File local, File localRepositoriesFolder) throws IOException {
        var repo = new GitRepository();
        repo.setId("design");
        var uri = local.getAbsolutePath();
        repo.setUri(uri);
        var repositoriesFolder = localRepositoriesFolder.getAbsolutePath();
        repo.setLocalRepositoriesFolder(repositoriesFolder);
        repo.setGcAutoDetach(false);
        repo.initialize(mockGitRootFactory("design", uri, local, repositoriesFolder, false, false));
        return repo;
    }

    static GitRootFactory mockGitRootFactory(String repositoryId, String uri, File gitRoot, String localRepositoriesFolder, boolean remote, boolean empty) throws IOException {
        GitRootFactory gitRootFactory = mock(GitRootFactory.class);
        when(gitRootFactory.create(repositoryId, uri, localRepositoriesFolder)).thenReturn(new GitRoot(remote, gitRoot, empty));
        return gitRootFactory;
    }

    /** Opens a repository over a Git root; the branch is the default one when {@code null}. */
    static GitRepository openRepository(String id,
                                        String uri,
                                        File gitRoot,
                                        String repositoriesFolder,
                                        @Nullable String branch,
                                        boolean remote,
                                        boolean empty) throws IOException {
        var repository = new GitRepository();
        repository.setId(id);
        repository.setUri(uri);
        repository.setLocalRepositoriesFolder(repositoriesFolder);
        if (branch != null) {
            repository.setBranch(branch);
        }
        repository.setGcAutoDetach(false);
        repository.initialize(mockGitRootFactory(id, uri, gitRoot, repositoriesFolder, remote, empty));
        return repository;
    }
}
