package org.openl.rules.repository.file;

import static java.nio.file.attribute.FileTime.fromMillis;

import java.io.Closeable;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.BiConsumer;

import lombok.Getter;
import lombok.Locked;
import lombok.Setter;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.rules.repository.IgnoredPaths;
import org.openl.rules.repository.IgnoringRepository;
import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.Features;
import org.openl.rules.repository.api.FeaturesBuilder;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Listener;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.api.UserInfo;
import org.openl.rules.repository.common.ChangesMonitor;
import org.openl.util.FileLockedException;
import org.openl.util.FileReplacement;
import org.openl.util.FileUtils;
import org.openl.util.IOUtils;

/**
 * A simple implementation of a file-system-based repository. This repository does not support versioning.
 *
 * <p>The {@link IgnoredPaths ignored paths} are out of reach: an ignored file is not listed and reading it finds
 * nothing, writing it is refused with {@link AccessDeniedException}, and a deletion that names it deletes nothing. A
 * deleted folder goes with everything in it, its ignored files included, as a deleted project does. A path a request
 * names is matched as the file system resolves it too, so neither a short name of Windows, such as {@code GIT~1}, nor
 * a link gets around the patterns. A save of a whole folder keeps the ignored files it holds, and the changes of an
 * ignored file or folder are not watched.
 *
 * <p>The changes made through one repository are made one at a time, and a reading waits for a change under way:
 * a folder saved whole is seen as it was or as it is saved, never half saved. A change made by another program is not
 * waited for: a file or a folder it deletes while the repository lists or reads it is not found, as if it was gone
 * before.
 *
 * @author Yury Molchan
 */
@Slf4j
public class FileSystemRepository implements Repository, IgnoringRepository, Closeable {

    @Getter
    @Setter
    private Path root;
    private ChangesMonitor monitor;
    @Getter
    @Setter
    private String id;
    @Setter
    private int listenerTimerPeriod = 10;
    @Getter
    @Setter
    private String name;
    /** The paths the repository neither shows nor changes. */
    @Getter
    private IgnoredPaths ignoredPaths = IgnoredPaths.of(null);
    /** The root as the file system resolves it, kept while the root stays the same. */
    private @Nullable ResolvedRoot resolvedRoot;
    /** Makes the changes one at a time, and the readings wait for a change under way. */
    private final ReadWriteLock lock = new ReentrantReadWriteLock();

    public void setUri(String path) {
        this.root = Path.of(path);
    }

    @Override
    public void setIgnoredPaths(String setting) {
        ignore(IgnoredPaths.of(setting));
    }

    /**
     * Keeps the given paths out of reach. Call it before the repository is used.
     */
    public final void ignore(IgnoredPaths paths) {
        this.ignoredPaths = paths;
    }

    public void initialize() {
        // The root folder is used as it is.
    }

    /**
     * Resolves a repository path against the root folder and keeps it inside the root.
     *
     * A path that points outside the root, such as an absolute path or one with leading parent
     * segments, is rejected. This keeps listing and traversal within the repository.
     *
     * @param path repository path to resolve
     * @return the resolved path located inside the repository root
     * @throws InvalidPathException if the path points outside the repository root
     */
    private Path resolveInRoot(String path) {
        var base = root.toAbsolutePath().normalize();
        var resolved = root.resolve(path);
        if (!resolved.toAbsolutePath().normalize().startsWith(base)) {
            throw new InvalidPathException(path, "Path is outside the repository root");
        }
        return resolved;
    }

    @Override
    @Locked.Read("lock")
    public List<FileData> list(String path) throws IOException {
        var directory = resolveInRoot(path);
        var list = new ArrayList<FileData>();
        if (Files.isDirectory(directory) && !isIgnored(directory)) {
            walkListed(directory, (file, attributes) -> {
                if (!FileReplacement.isTemporary(file)) {
                    addFileData(list, file, directory);
                }
            });
        }
        return list;
    }

    /**
     * Walks the files of a folder the listings show: a file, or a link to one, whose path is not ignored. An ignored
     * folder is not read. Each file is given with its attributes, those of the file a link points to for a link.
     *
     * <p>A file or a folder deleted by another program while the folder is walked is left out.
     */
    void walkListed(Path directory, BiConsumer<Path, BasicFileAttributes> onFile) throws IOException {
        Files.walkFileTree(directory, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                return isListed(dir) ? FileVisitResult.CONTINUE : FileVisitResult.SKIP_SUBTREE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                var target = attrs.isSymbolicLink() ? linkTarget(file) : attrs;
                if (target != null && target.isRegularFile() && isListed(file)) {
                    onFile.accept(file, target);
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException exc) throws IOException {
                if (isMissing(exc)) {
                    return FileVisitResult.CONTINUE;
                }
                throw exc;
            }
        });
    }

    /** The attributes of the file a link points to, or {@code null} when it points to nothing that can be read. */
    private static @Nullable BasicFileAttributes linkTarget(Path link) {
        try {
            return Files.readAttributes(link, BasicFileAttributes.class);
        } catch (IOException e) {
            return null;
        }
    }

    /** Adds the data of a file to the list. One deleted by another program meanwhile is left out. */
    private void addFileData(List<FileData> list, Path file, Path directory) {
        try {
            Optional.ofNullable(fileDataIfExists(file)).ifPresent(list::add);
        } catch (Exception ex) {
            log.warn("Failed to resolve '{}' in the directory '{}'.", file.getFileName(), directory, ex);
        }
    }

    /**
     * The data of a file or a folder, or {@code null} when it does not exist, such as one another program deleted after
     * it was found.
     */
    private @Nullable FileData fileDataIfExists(Path file) throws IOException {
        try {
            return getFileData(file);
        } catch (FileNotFoundException | NoSuchFileException e) {
            return null;
        }
    }

    /** Tells a failure caused by a file or a folder that does not exist, such as one deleted by another program. */
    private static boolean isMissing(Throwable e) {
        return e instanceof NoSuchFileException || e instanceof FileNotFoundException;
    }

    @Override
    @Locked.Read("lock")
    public @Nullable FileData check(String name) throws IOException {
        var file = resolveInRoot(name);
        return isIgnored(file) ? null : fileDataIfExists(file);
    }

    @Override
    @Locked.Read("lock")
    public @Nullable FileItem read(String name) throws IOException {
        var file = resolveInRoot(name);
        var data = isIgnored(file) ? null : fileDataIfExists(file);
        if (data == null) {
            return null;
        }
        try {
            return new FileItem(data, Files.newInputStream(file));
        } catch (NoSuchFileException e) {
            // Deleted by another program after it was found
            return null;
        }
    }

    /**
     * Tells whether a file or a folder in the repository is ignored, such as the output folder of a build found in a
     * project folder. A path outside the repository is not.
     */
    public boolean ignores(Path file) {
        var absolute = file.toAbsolutePath().normalize();
        var base = root.toAbsolutePath().normalize();
        return absolute.startsWith(base)
                && ignoredPaths.matches(base.relativize(absolute).toString().replace('\\', '/'));
    }

    /**
     * Whether a path of the repository goes through a link to a folder, which the listings never walk into: a path
     * read by its name would reach a file the repository does not show.
     */
    public boolean isLinked(String path) {
        var base = root.toAbsolutePath().normalize();
        var folder = base;
        for (var part : base.relativize(resolveInRoot(path).toAbsolutePath().normalize())) {
            folder = folder.resolve(part);
            if (!folder.equals(base) && Files.isSymbolicLink(folder) && Files.isDirectory(folder)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Tells whether a file or a folder met while listing is shown: its path is not ignored. A listing reads the names
     * the file system gives, so the path is matched as it is.
     */
    boolean isListed(Path file) {
        return !ignoredPaths.matches(nameOf(file));
    }

    /**
     * Tells whether a path a request names is ignored. It is matched as it is written and as the file system
     * resolves it, the links and the short names of Windows followed.
     */
    private boolean isIgnored(Path file) {
        return ignoredPaths.matches(nameOf(file)) || ignoredPaths.matches(realNameOf(file));
    }

    /**
     * The path of a file as the file system resolves it, relative to the root of the repository when it is inside it.
     * A file that does not exist yet is resolved by its nearest folder that exists. A path that cannot be resolved is
     * returned as it is written.
     */
    private String realNameOf(Path file) {
        var absolute = file.toAbsolutePath().normalize();
        var missing = new ArrayDeque<Path>();
        var existing = absolute;
        while (existing.getParent() != null && !Files.exists(existing, LinkOption.NOFOLLOW_LINKS)) {
            missing.push(existing.getFileName());
            existing = existing.getParent();
        }
        try {
            var real = existing.toRealPath();
            for (var part : missing) {
                real = real.resolve(part);
            }
            var realRoot = realRoot();
            var relative = real.startsWith(realRoot) ? realRoot.relativize(real) : real.subpath(0, real.getNameCount());
            return relative.toString().replace('\\', '/');
        } catch (IOException e) {
            return nameOf(file);
        }
    }

    private Path realRoot() throws IOException {
        var resolved = resolvedRoot;
        if (resolved == null || !resolved.root().equals(root)) {
            resolved = new ResolvedRoot(root, root.toRealPath());
            resolvedRoot = resolved;
        }
        return resolved.real();
    }

    private record ResolvedRoot(Path root, Path real) {
    }

    /** The path of a file relative to the root of the repository, its folders separated by {@code /}. */
    private String nameOf(Path file) {
        return root.relativize(file).toString().replace('\\', '/');
    }

    private void refuseIgnored(Path file) throws AccessDeniedException {
        if (isIgnored(file)) {
            throw new AccessDeniedException(nameOf(file), null, "The path is ignored by the repository.");
        }
    }

    @Override
    public FileData save(FileData data, InputStream stream) throws IOException {
        var saved = write(data, stream);
        invokeListener();
        return saved;
    }

    @Locked.Write("lock")
    private FileData write(FileData data, InputStream stream) throws IOException {
        var file = resolveInRoot(data.getName());
        refuseIgnored(file);
        return writeTo(file, data, stream);
    }

    private FileData writeTo(Path file, FileData data, InputStream stream) throws IOException {
        var parent = file.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        replace(stream, file);

        if (data.getModifiedAt() != null) {
            Files.setLastModifiedTime(file, fromMillis(data.getModifiedAt().getTime()));
        }
        return getFileData(file);
    }

    /**
     * {@inheritDoc}
     *
     * <p>An ignored file is left out.
     */
    @Override
    public List<FileData> save(List<FileItem> fileItems) throws IOException {
        var result = writeAll(fileItems);
        invokeListener();
        return result;
    }

    @Locked.Write("lock")
    private List<FileData> writeAll(List<FileItem> fileItems) throws IOException {
        var result = new ArrayList<FileData>();
        for (FileItem fileItem : fileItems) {
            var file = resolveInRoot(fileItem.getData().getName());
            if (!isIgnored(file)) {
                result.add(writeTo(file, fileItem.getData(), fileItem.getStream()));
            }
        }
        return result;
    }

    @Override
    public boolean delete(FileData data) throws IOException {
        var deleted = remove(data);
        if (deleted) {
            invokeListener();
        }
        return deleted;
    }

    @Locked.Write("lock")
    private boolean remove(FileData data) throws IOException {
        var file = resolveInRoot(data.getName());
        if (isIgnored(file)) {
            return false;
        }
        try {
            // A folder is deleted with everything in it, which deleting a project relies on.
            FileUtils.delete(file);
        } catch (FileNotFoundException e) {
            return false;
        } catch (FileSystemException e) {
            throw locked(e);
        }

        deleteEmptyParentFolders(file);
        return true;
    }

    @Override
    public boolean delete(List<FileData> data) throws IOException {
        var deleted = removeAll(data);
        if (deleted) {
            invokeListener();
        }
        return deleted;
    }

    @Locked.Write("lock")
    private boolean removeAll(List<FileData> data) {
        var deleted = false;
        for (var fd : data) {
            var f = resolveInRoot(fd.getName());
            deleted |= !isIgnored(f) && deleteQuietly(f);
        }
        return deleted;
    }

    /**
     * Deletes a file and the folders it leaves empty.
     *
     * @return {@code false} when the file cannot be deleted, for example, when it does not exist
     */
    private boolean deleteQuietly(Path file) {
        try {
            Files.delete(file);
        } catch (IOException ignored) {
            return false;
        }
        deleteEmptyParentFolders(file);
        return true;
    }

    private void deleteEmptyParentFolders(Path file) {
        var parent = file.getParent();
        while (parent != null && deleteIfEmpty(parent)) {
            parent = parent.equals(root) ? null : parent.getParent();
        }
    }

    /**
     * Deletes a folder when it is empty.
     *
     * @return {@code true} when the folder is deleted, {@code false} when it is not empty or cannot be deleted
     */
    private static boolean deleteIfEmpty(Path folder) {
        try (var stream = Files.list(folder)) {
            if (stream.findAny().isEmpty()) {
                Files.delete(folder);
                return true;
            }
            return false;
        } catch (IOException e) {
            log.warn("Failed to check or delete parent directory '{}'.", folder, e);
            return false;
        }
    }

    @Locked.Write("lock")
    private FileData copy(String srcName, FileData destData) throws IOException {
        var srcFile = resolveInRoot(srcName);
        if (isIgnored(srcFile)) {
            throw new FileNotFoundException("File '%s' is not found.".formatted(srcName));
        }
        var destFile = resolveInRoot(destData.getName());
        refuseIgnored(destFile);
        Files.createDirectories(destFile.getParent());
        try (var content = Files.newInputStream(srcFile)) {
            replace(content, destFile);
        }
        // The copy keeps the time the source was modified.
        Files.setLastModifiedTime(destFile, Files.getLastModifiedTime(srcFile));
        return getFileData(destFile);
    }

    private static void deleteFile(Path file) throws IOException {
        try {
            Files.deleteIfExists(file);
        } catch (FileSystemException e) {
            throw locked(e);
        }
    }

    /**
     * Writes the content into the file whole: another program reading the file meets it as it was or as it is
     * written, never half written, and a write that fails leaves the file as it was.
     */
    private static void replace(InputStream content, Path file) throws IOException {
        try {
            FileReplacement.replace(file, content::transferTo);
        } catch (FileSystemException e) {
            throw FileLockedException.lockedOr(e, file);
        }
    }

    /**
     * Tells an existing file the file system refuses to change from the other failures.
     *
     * <p>Such a file is held open by another program, as Excel does on Windows with a workbook it shows, or it is
     * read-only. It is reported as {@link FileLockedException}, naming the file the failure names.
     */
    private static IOException locked(FileSystemException e) {
        return e.getFile() == null ? e : FileLockedException.lockedOr(e, Path.of(e.getFile()));
    }

    @Override
    public void setListener(Listener callback) {
        if (monitor == null) {
            monitor = new ChangesMonitor(new FileChangesMonitor(getRoot(), this::isListed), listenerTimerPeriod);
        }
        monitor.setListener(callback);
    }

    @Override
    public List<FileData> listHistory(String name) {
        var file = resolveInRoot(name);
        try {
            var data = isIgnored(file) ? null : fileDataIfExists(file);
            return data == null ? List.of() : List.of(data);
        } catch (Exception ex) {
            log.warn("Failed to resolve a file '{}'.", file, ex);
            return List.of();
        }
    }

    @Override
    public @Nullable FileData checkHistory(String name, String version) throws IOException {
        var data = check(name);
        return data == null || isAt(data, version) ? data : null;
    }

    @Override
    public @Nullable FileItem readHistory(String name, String version) throws IOException {
        var item = read(name);
        if (item == null || isAt(item.getData(), version)) {
            return item;
        }
        IOUtils.closeQuietly(item.getStream());
        return null;
    }

    /** Whether the file is at the version given, or any version is asked for. */
    private static boolean isAt(FileData data, @Nullable String version) {
        return version == null || version.equals(data.getVersion());
    }

    @Override
    public boolean deleteHistory(FileData data) throws IOException {
        return (data.getVersion() == null || Objects.equals(data.getVersion(), getVersion(data.getName())))
                && delete(data);
    }

    @Override
    public FileData copyHistory(String srcName, FileData destData, String version) throws IOException {
        if (version == null || Objects.equals(version, getVersion(srcName))) {
            return copy(srcName, destData);
        }
        throw new FileNotFoundException("File versions are not supported.");
    }

    @Override
    public Features supports() {
        return new FeaturesBuilder(this).setVersions(false).setFolders(true).setComments(false).build();
    }

    /**
     * The attributes of a file.
     *
     * <p>A file that is not there, a path under a file among them, fails with {@link NoSuchFileException}. A file
     * that cannot be reached, such as one in a folder that cannot be traversed, fails otherwise: it is not taken for
     * missing.
     */
    private static BasicFileAttributes attributesOf(Path file) throws IOException {
        try {
            return Files.readAttributes(file, BasicFileAttributes.class);
        } catch (FileSystemException e) {
            if (e instanceof NoSuchFileException || !isUnderAFile(file)) {
                throw e;
            }
            throw new NoSuchFileException(file.toString());
        }
    }

    private static boolean isUnderAFile(Path file) {
        for (var parent = file.getParent(); parent != null; parent = parent.getParent()) {
            if (Files.isRegularFile(parent)) {
                return true;
            }
        }
        return false;
    }

    protected FileData getFileData(Path file) throws IOException {
        var attributes = attributesOf(file);
        var data = new FileData();

        data.setName(nameOf(file));
        data.setModifiedAt(new Date(attributes.lastModifiedTime().toMillis()));
        data.setVersion(getVersion(file));
        if (attributes.isRegularFile()) {
            data.setSize(attributes.size());
        }
        try {
            var owner = Files.getOwner(file);
            data.setAuthor(new UserInfo(owner.getName()));
        } catch (UnsupportedOperationException ignored) {
            // File system does not support owner attribute
        }
        return data;
    }

    @Override
    public void close() {
        if (monitor != null) {
            monitor.release();
            monitor = null;
        }
    }

    protected void invokeListener() {
        if (monitor != null) {
            // Workaround
            // Can be null because in some cases LocalRepository can be not initialized
            monitor.fireOnChange();
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>A folder deleted by another program while it is listed is left out. A folder that cannot be read fails the
     * listing, rather than leaving out what it holds: a scan of the projects would take them for deleted.
     */
    @Override
    @Locked.Read("lock")
    public List<FileData> listFolders(String path) throws IOException {
        var files = new ArrayList<FileData>();
        for (var folder : foldersIn(resolveInRoot(path))) {
            Optional.ofNullable(fileDataIfExists(folder)).ifPresent(files::add);
        }
        return files;
    }

    /**
     * The listed folders of a directory; none when the directory does not exist, is deleted meanwhile or is a file. A
     * directory or a folder in it that cannot be read fails the listing.
     */
    private List<Path> foldersIn(Path directory) throws IOException {
        try (var stream = Files.list(directory)) {
            // An ignored entry is never read, so a broken link among them fails nothing
            return stream.filter(file -> isListed(file) && isFolder(file)).toList();
        } catch (NoSuchFileException | NotDirectoryException e) {
            // Missing, deleted by another program meanwhile, or a file
            return List.of();
        } catch (UncheckedIOException e) {
            // A failure while the entries of the directory are read
            if (isMissing(e.getCause())) {
                return List.of();
            }
            throw e.getCause();
        }
    }

    /** Whether a file is a folder. A file deleted meanwhile is not; one whose kind cannot be read fails the listing. */
    @SneakyThrows(IOException.class)
    private static boolean isFolder(Path file) {
        try {
            return Files.readAttributes(file, BasicFileAttributes.class).isDirectory();
        } catch (NoSuchFileException e) {
            return false;
        }
    }

    // A plain folder keeps no versions; the local repository overrides it and reads the version of the file.
    @SuppressWarnings("java:S1172")
    protected String getVersion(Path file) {
        return null;
    }

    // A plain folder keeps no versions; the local repository overrides it and reads the version of the path.
    @SuppressWarnings("java:S1172")
    protected String getVersion(String path) throws IOException {
        return null;
    }

    @Override
    public List<FileData> listFiles(String path, String version) throws IOException {
        if (version == null || Objects.equals(version, getVersion(path))) {
            return list(path);
        }

        return Collections.emptyList();
    }

    /**
     * {@inheritDoc}
     *
     * <p>A change of an ignored file is left out, and a full save keeps the ignored files of the folder.
     */
    @Override
    public @Nullable FileData save(FileData folderData,
                                   Iterable<FileItem> files,
                                   ChangesetType changesetType) throws IOException {
        var saved = writeFolder(folderData, files, changesetType);
        invokeListener();
        return saved;
    }

    @Locked.Write("lock")
    private @Nullable FileData writeFolder(FileData folderData,
                                           Iterable<FileItem> files,
                                           ChangesetType changesetType) throws IOException {
        var folder = resolveInRoot(folderData.getName());
        refuseIgnored(folder);
        // Add new files and update existing ones
        var savedFiles = new HashSet<Path>();
        for (var change : files) {
            var file = resolveInRoot(change.getData().getName());
            if (!isIgnored(file)) {
                apply(change, file);
                savedFiles.add(file);
            }
        }

        if (changesetType == ChangesetType.FULL) {
            removeAbsentFiles(folder, savedFiles);
        }
        return Files.exists(folder) ? getFileData(folder) : null;
    }

    /** Writes a file a change gives content, and deletes one it gives none, unless it is gone already. */
    private static void apply(FileItem change, Path file) throws IOException {
        var stream = change.getStream();
        if (stream == null) {
            deleteFile(file);
            return;
        }
        Files.createDirectories(file.getParent());
        replace(stream, file);
        var modifiedAt = change.getData().getModifiedAt();
        if (modifiedAt != null) {
            Files.setLastModifiedTime(file, fromMillis(modifiedAt.getTime()));
        }
    }

    private void removeAbsentFiles(Path directory, Set<Path> toSave) throws IOException {
        if (!Files.exists(directory)) {
            return;
        }
        Files.walkFileTree(directory, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                return isListed(dir) ? FileVisitResult.CONTINUE : FileVisitResult.SKIP_SUBTREE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                // The temporary file of a write under way is not a file of the folder.
                if (!toSave.contains(file) && isListed(file) && !FileReplacement.isTemporary(file)) {
                    deleteAbsentFile(file);
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                if (exc != null) {
                    throw exc;
                }
                // Don't delete the root folder of the change
                if (!dir.equals(directory)) {
                    deleteIfEmpty(dir);
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static void deleteAbsentFile(Path file) {
        try {
            Files.delete(file);
        } catch (IOException e) {
            log.warn("Failed to delete a file: '{}'", file, e);
        }
    }

}
