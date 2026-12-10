package org.openl.rules.repository.git;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The failure to reach a remote repository names its address without the credentials the address carries.
 *
 * @author Yury Molchan
 */
class GitRepositoryUriMessageTest {

    private static final String URI = "https://jdoe:s3cret@openl.invalid/rules.git";

    @TempDir
    private Path root;

    @Test
    void anUnknownHostIsReportedWithoutTheCredentialsOfTheAddress() throws IOException {
        var repositoriesFolder = root.toString();
        var gitRootFactory = TestGitUtils.mockGitRootFactory("design", URI, root.resolve("design").toFile(),
                repositoriesFolder, true, true);
        try (var repository = new GitRepository()) {
            repository.setId("design");
            repository.setUri(URI);
            repository.setLocalRepositoriesFolder(repositoriesFolder);

            // The start only logs the failure; the first read reports it
            repository.initialize(gitRootFactory);
            var failure = assertThrows(IllegalArgumentException.class, () -> repository.list(""));

            var message = failure.getMessage();
            assertTrue(message.contains("https://openl.invalid/rules.git"), message);
            assertFalse(message.contains("s3cret"), message);
            assertFalse(message.contains("jdoe"), message);
        }
    }
}
