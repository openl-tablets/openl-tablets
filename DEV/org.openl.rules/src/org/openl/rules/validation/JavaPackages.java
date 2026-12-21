package org.openl.rules.validation;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.FileSystemNotFoundException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.zip.ZipFile;

import org.jspecify.annotations.Nullable;

import org.openl.classloader.OpenLClassLoader;

/**
 * Tells whether a class loader sees a Java package or a class of a given name.
 *
 * <p>A package exists when a module of the JDK has it. It also exists when a folder or an archive of the class path
 * holds a class or a resource in it. The parents of the class loader count too, and so do the projects a class loader
 * of OpenL depends on, with the classes they generate. The archives that the manifest of an archive links count too. A
 * multi-release archive gives the classes of its versions as the classes of their packages.
 *
 * <p>The answer is "yes" when a part of the class path cannot be read, such as an archive inside another archive. Thus
 * a package is never told missing by mistake. One instance reads each archive once.
 */
final class JavaPackages {

    /** The mark between the parts of the name of a package. */
    private static final char PACKAGE_SEPARATOR = '.';
    /** The mark between the folders of the path of an entry of the class path. */
    private static final char FOLDER_SEPARATOR = '/';
    /** The end of the path of the file of a class. */
    private static final String CLASS_FILE_EXTENSION = ".class";

    /** What each archive of the class path holds, or nothing when the archive cannot be read. */
    private final Map<Path, Optional<Archive>> archives = new HashMap<>();

    /**
     * What an archive holds.
     *
     * @param folders the folders of its entries, each with every folder above it
     * @param linked  the archives and the folders that its manifest adds to the class path ({@code Class-Path})
     */
    private record Archive(Set<String> folders, List<Path> linked) {
    }
    /** The answers given, by the class loader and the name. */
    private final Map<ClassLoader, Map<String, Boolean>> answers = new IdentityHashMap<>();

    /** Whether the class loader sees a package or a class of the name. */
    boolean exists(ClassLoader loader, String name) {
        return answers.computeIfAbsent(loader, key -> new HashMap<>())
                .computeIfAbsent(name, key -> find(loader, name));
    }

    private boolean find(ClassLoader loader, String name) {
        var path = name.replace(PACKAGE_SEPARATOR, FOLDER_SEPARATOR);
        var folder = path + FOLDER_SEPARATOR;
        var loaders = OpenLClassLoader.visibleFrom(loader);
        if (loaders.stream().anyMatch(visible -> defines(visible, name)) || isOfJdk(name) || loader.getResource(folder) != null
                || loader.getResource(path + CLASS_FILE_EXTENSION) != null) {
            return true;
        }
        var seen = new HashSet<Path>();
        return classPathOf(loaders).map(entries -> entries.stream().anyMatch(entry -> holds(entry, folder, seen)))
                .orElse(true);
    }

    /** Whether the class loader itself loaded or generates a class of the package. */
    private static boolean defines(ClassLoader loader, String name) {
        return loader.getDefinedPackage(name) != null
                || loader instanceof OpenLClassLoader own && own.generatesPackage(name);
    }

    private static boolean isOfJdk(String name) {
        return ModuleLayer.boot().modules().stream().anyMatch(module -> module.getPackages().contains(name));
    }

    /**
     * The folders and the archives of the class path of the class loaders. Empty when a part of the class path is not a
     * file, or a class loader does not tell its class path.
     */
    private static Optional<Set<Path>> classPathOf(Set<ClassLoader> loaders) {
        var entries = new LinkedHashSet<Path>();
        for (var loader : loaders) {
            var own = ownClassPathOf(loader);
            if (own.isEmpty()) {
                return Optional.empty();
            }
            entries.addAll(own.get());
        }
        return Optional.of(entries);
    }

    /**
     * The folders and the archives of the class path of one class loader, without its parents. Empty when a part of
     * the class path is not a file, or the class loader does not tell its class path.
     */
    private static Optional<List<Path>> ownClassPathOf(ClassLoader loader) {
        if (loader instanceof URLClassLoader urls) {
            var entries = new ArrayList<Path>();
            for (var url : urls.getURLs()) {
                var entry = pathOf(url);
                if (entry.isEmpty()) {
                    return Optional.empty();
                }
                entries.add(entry.get());
            }
            return Optional.of(entries);
        }
        if (loader == ClassLoader.getSystemClassLoader()) {
            return Optional.of(Arrays.stream(System.getProperty("java.class.path", "").split(File.pathSeparator))
                    .filter(entry -> !entry.isBlank())
                    .map(Path::of)
                    .toList());
        }
        return loader == ClassLoader.getPlatformClassLoader() ? Optional.of(List.of()) : Optional.empty();
    }

    private static Optional<Path> pathOf(URL url) {
        try {
            return pathOf(url.toURI());
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
    }

    private static Optional<Path> pathOf(URI uri) {
        try {
            return "file".equals(uri.getScheme()) ? Optional.of(Path.of(uri)) : Optional.empty();
        } catch (IllegalArgumentException | FileSystemNotFoundException e) {
            return Optional.empty();
        }
    }

    /**
     * Whether a folder or an archive holds an entry in the folder of the package. The archives that the manifest of an
     * archive links count too. An archive that cannot be read may hold it.
     *
     * @param seen the parts of the class path already looked at, as two archives can link each other
     */
    private boolean holds(Path entry, String folder, Set<Path> seen) {
        if (!seen.add(entry)) {
            return false;
        }
        if (Files.isDirectory(entry)) {
            return Files.isDirectory(entry.resolve(folder));
        }
        return Files.isRegularFile(entry) && archives.computeIfAbsent(entry, JavaPackages::archiveOf)
                .map(archive -> archive.folders().contains(folder) || archive.linked()
                        .stream()
                        .anyMatch(linked -> holds(linked, folder, seen)))
                .orElse(true);
    }

    /**
     * What an archive holds. A multi-release archive gives the classes of its versions as the classes of their
     * packages. Nothing when the archive cannot be read, or its manifest links a part of the class path that is not a
     * file.
     */
    private static Optional<Archive> archiveOf(Path path) {
        var folders = new HashSet<String>();
        try (var archive = new JarFile(path.toFile(), false, ZipFile.OPEN_READ, Runtime.version())) {
            archive.versionedStream().forEach(entry -> addFolders(entry.getName(), folders));
            return linkedOf(path, archive.getManifest()).map(linked -> new Archive(folders, linked));
        } catch (IOException | UncheckedIOException | SecurityException e) {
            return Optional.empty();
        }
    }

    /** The parts of the class path that the manifest of an archive adds. Nothing when one of them is not a file. */
    private static Optional<List<Path>> linkedOf(Path archive, @Nullable Manifest manifest) {
        var classPath = manifest == null ? null : manifest.getMainAttributes().getValue(Attributes.Name.CLASS_PATH);
        if (classPath == null || classPath.isBlank()) {
            return Optional.of(List.of());
        }
        var linked = new ArrayList<Path>();
        for (var link : classPath.trim().split("\\s+")) {
            var path = resolve(archive, link);
            if (path.isEmpty()) {
                return Optional.empty();
            }
            linked.add(path.get());
        }
        return Optional.of(linked);
    }

    /** The part of the class path that a link of the manifest names, relative to the archive. */
    private static Optional<Path> resolve(Path archive, String link) {
        try {
            return pathOf(archive.toUri().resolve(link));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** Adds the folder of the path of an entry, and every folder above it. */
    private static void addFolders(String path, Set<String> folders) {
        var end = path.lastIndexOf(FOLDER_SEPARATOR);
        while (end > 0) {
            folders.add(path.substring(0, end + 1));
            end = path.lastIndexOf(FOLDER_SEPARATOR, end - 1);
        }
    }
}
