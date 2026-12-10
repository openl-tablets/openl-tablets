package org.openl.rules.maven;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.regex.Pattern;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import org.openl.info.OpenLVersion;
import org.openl.util.IOUtils;

/**
 * Internal. Pack all files in a source directory to a jar file.
 *
 * @author Yury Molchan
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class JarArchiver extends SimpleFileVisitor<Path> {
    private static final int BUFFER_SIZE = 64 * 1024;
    private static final Pattern BACK_SLASH = Pattern.compile("\\\\");

    private static final Attributes.Name CREATED_BY = new Attributes.Name("Created-By");

    private final Path dir;
    private final Path manifestFile;
    private final JarOutputStream zos;
    private final byte[] buffer = new byte[BUFFER_SIZE];

    /**
     * Packs all files of a directory into a jar file, which is written anew.
     *
     * <p>The manifest of the directory, when it has one, is the manifest of the jar. The plugin adds its own
     * attributes only when the manifest lacks them.
     *
     * @param sourceDir a not empty directory for compressing.
     * @param file      a jar file.
     */
    static void archive(File sourceDir, File file) throws IOException {
        var path = sourceDir.toPath();
        var manifestFile = path.resolve(JarFile.MANIFEST_NAME);
        var man = new Manifest();
        if (Files.isRegularFile(manifestFile)) {
            try (var manifest = Files.newInputStream(manifestFile)) {
                man.read(manifest);
            }
        }
        man.getMainAttributes().putIfAbsent(Attributes.Name.MANIFEST_VERSION, "1.0");
        man.getMainAttributes().putIfAbsent(CREATED_BY, "OpenL Maven Plugin v" + OpenLVersion.getVersion());
        try (var zos = new JarOutputStream(Files.newOutputStream(file.toPath()), man)) {
            Files.walkFileTree(path, new JarArchiver(path, manifestFile, zos));
        }
    }

    @Override
    public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
        if (file.equals(manifestFile)) {
            // Already written as the manifest of the jar
            return FileVisitResult.CONTINUE;
        }
        // A directory was defined for compression, so make inner files relative to a base directory
        var relativePath = dir.relativize(file).toString();
        var zipPath = BACK_SLASH.matcher(relativePath).replaceAll("/");

        try (InputStream fis = Files.newInputStream(file)) {
            var entry = new JarEntry(zipPath);
            zos.putNextEntry(entry);
            IOUtils.copy(fis, zos, buffer);
        }
        return FileVisitResult.CONTINUE;
    }
}
