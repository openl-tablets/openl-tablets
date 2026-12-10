package org.openl.studio.projects.service.files;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.Lock;
import java.util.function.Supplier;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import com.google.common.util.concurrent.Striped;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.rules.repository.api.ChangesetType;
import org.openl.rules.repository.api.Features;
import org.openl.rules.repository.api.FeaturesBuilder;
import org.openl.rules.repository.api.FileData;
import org.openl.rules.repository.api.FileItem;
import org.openl.rules.repository.api.Listener;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.repository.api.UserInfo;
import org.openl.util.FileTool;
import org.openl.util.FileUtils;
import org.openl.util.StringUtils;

/**
 * The files of a project kept as an archive, read and written one by one as the files of a project kept in folders.
 *
 * <p>A repository without folders keeps a project as one archive. Every change of its files is one commit of the
 * whole archive: the archive is written anew with the change, and saved back. The commit is the current user's and
 * carries a message naming the change, as a commit of a closed project kept in folders does. Two changes of one
 * archive are made one after the other, so neither undoes the other.
 *
 * <p>A file is read from the archive as it is stored, and a change streams the archive through a temporary file:
 * neither keeps the archive or its content in memory.
 *
 * <p>A file is named by its path in the repository: the path of the project, a slash, and its path in the archive. No
 * folder is stored: a folder is the files under it, and deleting a folder deletes them. History is not served here:
 * it is read from the design repository.
 */
@RequiredArgsConstructor
final class ArchivedProjectRepository implements Repository {

    /** The lock of each archive, held from the read of the archive to the save of the changed one. */
    private static final Striped<Lock> ARCHIVES = Striped.lock(64);

    private final Repository delegate;
    /** The path the archive of the project is stored at in the delegate. */
    private final String projectPath;
    /** Resolved lazily: only a write needs the author. */
    private final Supplier<UserInfo> author;

    @Override
    public String getId() {
        return delegate.getId();
    }

    @Override
    public String getName() {
        return delegate.getName();
    }

    @Override
    public Features supports() {
        return new FeaturesBuilder(this).setFolders(true).setVersions(false).build();
    }

    /**
     * {@inheritDoc}
     *
     * <p>The archive is read through without its content being kept: a listing costs one pass over the archive.
     */
    @Override
    public List<FileData> list(String path) throws IOException {
        var folder = inArchive(path);
        var result = new ArrayList<FileData>();
        try (var zip = openArchive()) {
            if (zip != null) {
                for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                    if (!entry.isDirectory() && isUnder(entry.getName(), folder)) {
                        result.add(fileData(entry.getName(), entry.getSize(), entry.getTime()));
                    }
                }
            }
        }
        return result;
    }

    @Override
    public @Nullable FileData check(String name) throws IOException {
        var path = inArchive(name);
        try (var zip = openArchive()) {
            var entry = zip == null ? null : seek(zip, path);
            return entry == null ? null : fileData(path, entry.getSize(), entry.getTime());
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>The archive is read up to the file, and the file is streamed from it: nothing else of the archive is kept.
     */
    @Override
    public @Nullable FileItem read(String name) throws IOException {
        var path = inArchive(name);
        var zip = openArchive();
        if (zip == null) {
            return null;
        }
        try {
            var entry = seek(zip, path);
            if (entry != null) {
                // The caller closes the stream, and the archive with it.
                return new FileItem(fileData(path, entry.getSize(), entry.getTime()), zip);
            }
        } catch (IOException | RuntimeException e) {
            zip.close();
            throw e;
        }
        zip.close();
        return null;
    }

    @Override
    public FileData save(FileData data, InputStream stream) throws IOException {
        var path = inArchive(data.getName());
        var written = rewrite(List.of(new FileItem(data, stream)), List.of(),
                AuthoringRepository.SAVE_PREFIX + AuthoringRepository.nameOf(data));
        return fileData(path, written == null ? 0 : written.getOrDefault(path, 0L), System.currentTimeMillis());
    }

    @Override
    public List<FileData> save(List<FileItem> fileItems) throws IOException {
        var written = rewrite(fileItems, List.of(), AuthoringRepository.SAVE_PREFIX + "files");
        var sizes = written == null ? Map.<String, Long>of() : written;
        var now = System.currentTimeMillis();
        return fileItems.stream()
                .map(item -> inArchive(item.getData().getName()))
                .map(path -> fileData(path, sizes.getOrDefault(path, 0L), now))
                .toList();
    }

    /**
     * {@inheritDoc}
     *
     * <p>A full changeset makes the folder hold exactly the files it carries. A file given without content is deleted,
     * and so are the files under it.
     */
    @Override
    public FileData save(FileData folderData, Iterable<FileItem> changes, ChangesetType changesetType)
            throws IOException {
        var cleared = changesetType == ChangesetType.FULL
                ? List.of(inArchive(folderData.getName()))
                : List.<String>of();
        var comment = StringUtils.isBlank(folderData.getComment()) ? "Update files" : folderData.getComment();
        rewrite(changes, cleared, comment);
        return folderData;
    }

    @Override
    public boolean delete(FileData data) throws IOException {
        return delete(List.of(data));
    }

    @Override
    public boolean delete(List<FileData> data) throws IOException {
        var paths = data.stream().map(file -> inArchive(file.getName())).toList();
        var name = data.size() == 1 ? AuthoringRepository.nameOf(data.getFirst()) : "files";
        return rewrite(List.of(), paths, AuthoringRepository.DELETE_PREFIX + name) != null;
    }

    @Override
    public void setListener(Listener callback) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<FileData> listHistory(String name) {
        throw new UnsupportedOperationException();
    }

    @Override
    public FileData checkHistory(String name, String version) {
        throw new UnsupportedOperationException();
    }

    @Override
    public FileItem readHistory(String name, String version) {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean deleteHistory(FileData data) {
        throw new UnsupportedOperationException();
    }

    @Override
    public FileData copyHistory(String srcName, FileData destData, String version) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<FileData> listFolders(String path) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<FileData> listFiles(String path, String version) {
        throw new UnsupportedOperationException();
    }

    /**
     * Saves the archive with the change, in one commit of the current user.
     *
     * <p>The changes are written first, each read once while it is the change at hand: a change given without content
     * deletes its path. The files of the archive follow, but for those written again and those under a path deleted.
     * The archive is not saved when the change neither writes nor deletes a file.
     *
     * @param changes the files written, and the paths deleted given without content
     * @param cleared the paths deleted with everything under them, before the files written
     * @return the size of each file written, by its path in the archive, or {@code null} when nothing changed
     */
    private @Nullable Map<String, Long> rewrite(Iterable<FileItem> changes, Collection<String> cleared, String comment)
            throws IOException {
        // Made before the lock is taken: a failure to make it leaves the lock free.
        var archive = FileTool.createTempFile("openl-archive-", ".zip");
        try {
            var lock = ARCHIVES.get(delegate.getId() + ':' + projectPath);
            lock.lock();
            try {
                return rewrite(archive, changes, cleared, comment);
            } finally {
                lock.unlock();
            }
        } finally {
            FileUtils.deleteQuietly(archive);
        }
    }

    /** Writes the archive with the change into the file given, and saves it unless nothing changed. */
    private @Nullable Map<String, Long> rewrite(Path archive,
                                                Iterable<FileItem> changes,
                                                Collection<String> cleared,
                                                String comment) throws IOException {
        var written = new HashMap<String, Long>();
        var deleted = new ArrayList<>(cleared);
        boolean dropped;
        try (var out = new ZipOutputStream(Files.newOutputStream(archive))) {
            for (var change : changes) {
                var path = inArchive(change.getData().getName());
                if (change.getStream() == null) {
                    deleted.add(path);
                } else {
                    written.put(path, write(out, path, change.getStream()));
                }
            }
            dropped = copyKept(out, written, deleted);
        }
        if (written.isEmpty() && !dropped) {
            return null;
        }
        var data = new FileData();
        data.setName(projectPath);
        // A repository such as AWS S3 declares the length of what it stores before it reads the stream.
        data.setSize(Files.size(archive));
        data.setAuthor(author.get());
        data.setComment(comment);
        try (var content = Files.newInputStream(archive)) {
            delegate.save(data, content);
        }
        return written;
    }

    /**
     * Copies the files of the stored archive the change keeps into the archive written, and answers whether the change
     * left out any of them.
     */
    private boolean copyKept(ZipOutputStream out, Map<String, Long> written, Collection<String> deleted)
            throws IOException {
        var dropped = false;
        try (var zip = openArchive()) {
            if (zip == null) {
                return false;
            }
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (!entry.isDirectory() && !keep(zip, entry, out, written, deleted)) {
                    dropped = true;
                }
            }
        }
        return dropped;
    }

    /** Writes a file into the archive, and answers its size. */
    private static long write(ZipOutputStream out, String path, InputStream content) throws IOException {
        out.putNextEntry(new ZipEntry(path));
        try (content) {
            var size = content.transferTo(out);
            out.closeEntry();
            return size;
        }
    }

    /**
     * Copies a file of the stored archive into the archive written, unless the change writes it again or deletes it,
     * and answers whether it was copied.
     */
    private static boolean keep(ZipInputStream zip,
                                ZipEntry entry,
                                ZipOutputStream out,
                                Map<String, Long> written,
                                Collection<String> deleted) throws IOException {
        var name = entry.getName();
        if (written.containsKey(name) || deleted.stream().anyMatch(path -> isUnder(name, path))) {
            return false;
        }
        var copy = new ZipEntry(name);
        copy.setTime(Math.max(entry.getTime(), 0));
        out.putNextEntry(copy);
        zip.transferTo(out);
        out.closeEntry();
        return true;
    }

    /** The path in the archive of a repository path: empty for the project itself. */
    private String inArchive(String name) {
        var path = name.endsWith("/") ? name.substring(0, name.length() - 1) : name;
        return path.equals(projectPath) ? "" : path.substring(projectPath.length() + 1);
    }

    /** Whether the path in the archive is the one of the folder or the file given, or lies under it. */
    private static boolean isUnder(String name, String path) {
        return path.isEmpty() || name.equals(path) || name.startsWith(path + "/");
    }

    private FileData fileData(String path, long size, long time) {
        var data = new FileData();
        data.setName(projectPath + "/" + path);
        data.setSize(size);
        data.setModifiedAt(new Date(Math.max(time, 0)));
        return data;
    }

    /** The archive of the project as it is stored now, or {@code null} when there is none. */
    private @Nullable ZipInputStream openArchive() throws IOException {
        var item = delegate.read(projectPath);
        return item == null ? null : new ZipInputStream(item.getStream());
    }

    /** The archive read up to the file at the path, or {@code null} when the archive holds no such file. */
    private static @Nullable ZipEntry seek(ZipInputStream zip, String path) throws IOException {
        for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
            if (!entry.isDirectory() && entry.getName().equals(path)) {
                return entry;
            }
        }
        return null;
    }
}
