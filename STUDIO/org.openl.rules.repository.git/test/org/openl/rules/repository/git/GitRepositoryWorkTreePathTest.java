package org.openl.rules.repository.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A path of the repository is resolved to a file of the working tree, never to a file outside it.
 *
 * @author Yury Molchan
 */
class GitRepositoryWorkTreePathTest {

    @TempDir
    private Path root;

    @Test
    void resolvesAPathOfTheRepositoryInTheWorkingTree() {
        assertEquals(root.resolve("rules/project1/rules.xml"),
                GitRepository.resolveInside(root, "rules/project1/rules.xml"));
    }

    @Test
    void refusesAPathTheFileSystemTakesAsAbsolute() {
        // What a path starting with a drive is on Windows, where the check of the path itself lets it through
        var absolute = root.resolveSibling("outside.txt").toAbsolutePath().toString();

        assertThrows(InvalidPathException.class, () -> GitRepository.resolveInside(root, absolute));
    }
}
