package org.openl.rules.validation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.Attributes;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JavaPackagesTest {

    private final JavaPackages packages = new JavaPackages();

    @Test
    void findsThePackagesAndTheClassesOfTheJdk() throws Exception {
        try (var loader = loaderOf()) {
            assertTrue(packages.exists(loader, "java.time"));
            assertTrue(packages.exists(loader, "java.util.List"));
            assertFalse(packages.exists(loader, "com.example.missing"));
        }
    }

    /** An archive need not hold an entry for a folder, so its entries are read. */
    @Test
    void findsAPackageOfAnArchiveWithNoEntriesForFolders(@TempDir Path folder) throws Exception {
        var archive = writeArchive(folder.resolve("model.jar"), null, "com/acme/model/Policy.class");

        try (var loader = loaderOf(archive.toUri().toURL())) {
            assertTrue(packages.exists(loader, "com.acme.model"));
            assertTrue(packages.exists(loader, "com.acme"));
            assertFalse(packages.exists(loader, "com.acme.rating"));
            assertFalse(packages.exists(loader, "com.example.missing"));
        }
    }

    /** The manifest of an archive adds the archives it links to the class path. */
    @Test
    void findsAPackageOfAnArchiveThatTheManifestOfAnotherLinks(@TempDir Path folder) throws Exception {
        writeArchive(folder.resolve("lib/model.jar"), null, "com/acme/model/Policy.class");
        var manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(Attributes.Name.CLASS_PATH, "lib/model.jar lib/rating.jar");
        var app = writeArchive(folder.resolve("app.jar"), manifest, "com/acme/app/Main.class");

        try (var loader = loaderOf(app.toUri().toURL())) {
            assertTrue(packages.exists(loader, "com.acme.model"));
            assertTrue(packages.exists(loader, "com.acme.app"));
            assertFalse(packages.exists(loader, "com.acme.rating"));
        }
    }

    /** A multi-release archive gives the classes of its versions as the classes of their packages. */
    @Test
    void findsAPackageOfTheVersionsOfAMultiReleaseArchive(@TempDir Path folder) throws Exception {
        var entry = "META-INF/versions/17/com/acme/model/Policy.class";
        var manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(Attributes.Name.MULTI_RELEASE, "true");
        var multiRelease = writeArchive(folder.resolve("multi.jar"), manifest, entry);
        var plain = writeArchive(folder.resolve("plain.jar"), null, entry);

        try (var loader = loaderOf(multiRelease.toUri().toURL())) {
            assertTrue(packages.exists(loader, "com.acme.model"));
        }
        try (var loader = loaderOf(plain.toUri().toURL())) {
            assertFalse(packages.exists(loader, "com.acme.model"));
        }
    }

    @Test
    void findsAPackageOfAFolder(@TempDir Path folder) throws Exception {
        Files.createDirectories(folder.resolve("com/acme/model"));

        try (var loader = loaderOf(folder.toUri().toURL())) {
            assertTrue(packages.exists(loader, "com.acme.model"));
            assertFalse(packages.exists(loader, "com.acme.rating"));
        }
    }

    /** What the class path holds is not known, so the package may exist. */
    @Test
    void findsAnyPackageWhenAPartOfTheClassPathCannotBeRead(@TempDir Path folder) throws Exception {
        var notAnArchive = Files.writeString(folder.resolve("broken.jar"), "not an archive");
        try (var loader = loaderOf(notAnArchive.toUri().toURL())) {
            assertTrue(packages.exists(loader, "com.example.missing"));
        }
        try (var loader = loaderOf(URI.create("jrt:/java.base/").toURL())) {
            assertTrue(packages.exists(loader, "com.example.missing"));
        }
        var unknown = new ClassLoader(null) {
        };
        assertTrue(packages.exists(unknown, "com.example.missing"));
    }

    /** Writes an archive of empty entries, with no entries for folders. */
    private static Path writeArchive(Path archive, @Nullable Manifest manifest, String... entries) throws Exception {
        Files.createDirectories(archive.getParent());
        try (var out = manifest == null
                ? new JarOutputStream(Files.newOutputStream(archive))
                : new JarOutputStream(Files.newOutputStream(archive), manifest)) {
            for (var entry : entries) {
                out.putNextEntry(new ZipEntry(entry));
                out.closeEntry();
            }
        }
        return archive;
    }

    /** A class loader of the given class path with the JDK alone as its parent. */
    private static URLClassLoader loaderOf(URL... classPath) {
        return new URLClassLoader(classPath, null);
    }
}
