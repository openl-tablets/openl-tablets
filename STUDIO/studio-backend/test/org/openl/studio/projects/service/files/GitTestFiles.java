package org.openl.studio.projects.service.files;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.git.GitRepositoryFactory;

/**
 * Opens the Git repository and writes the files the tests of this package work on.
 *
 * @author Yury Molchan
 */
final class GitTestFiles {

    private GitTestFiles() {
    }

    static Repository openGitRepository(File remoteRoot, File localRepositoriesFolder) {
        return new GitRepositoryFactory().create(key -> switch (key) {
            case "id" -> "design";
            case "uri" -> remoteRoot.toURI().toString();
            case "local-repositories-folder" -> localRepositoriesFolder.getAbsolutePath();
            default -> null;
        });
    }

    static void writeFile(File file, String content) throws IOException {
        Files.createDirectories(file.toPath().getParent());
        Files.writeString(file.toPath(), content);
    }
}
