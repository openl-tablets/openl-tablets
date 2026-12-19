package org.openl.rules.maven;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarFile;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The jar of the compiled classes of a project.
 *
 * @author Yury Molchan
 */
class JarArchiverTest {

    @TempDir
    Path dir;

    @Test
    void keepsTheManifestOfTheClassesFolder() throws IOException {
        var classes = Files.createDirectories(dir.resolve("classes"));
        Files.createDirectories(classes.resolve("META-INF"));
        Files.writeString(classes.resolve("META-INF/MANIFEST.MF"), "Manifest-Version: 1.0\nImplementation-Title: rules\n\n");
        Files.writeString(classes.resolve("a.txt"), "a");
        var jar = dir.resolve("classes.jar");

        JarArchiver.archive(classes.toFile(), jar.toFile());

        try (var jarFile = new JarFile(jar.toFile())) {
            assertEquals("rules", jarFile.getManifest().getMainAttributes().getValue("Implementation-Title"));
            assertEquals("a", new String(jarFile.getInputStream(jarFile.getEntry("a.txt")).readAllBytes(), StandardCharsets.UTF_8));
        }
    }
}
