package org.openl.rules.repository.folder;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

import org.openl.rules.repository.api.FileItem;
import org.openl.util.IOUtils;
import org.openl.util.RuntimeExceptionWrapper;
import org.openl.util.StringUtils;

/**
 * The files under a folder, as changes to write into a repository folder.
 *
 * <p>Each file is named by its path under the folder walked, with {@code /} between the names, after the repository
 * folder it is written to. The folder walked may be the root of an archive or a folder of any file system.
 *
 * <p>The content of a file can be read only while it is the file at hand: taking the next file, or closing the changes,
 * closes it.
 */
public class FileChangesFromFolder implements Iterable<FileItem>, AutoCloseable {

    private static final Predicate<Path> ACCEPT_ALL = path -> true;

    private final Path walkRoot;
    private final Stream<Path> stream;
    private final String folderTo;
    private final List<FileAdaptor> fileAdaptors;
    /** The stream of the file taken last, closed once the next file is taken or the changes are closed. */
    private @Nullable InputStream opened;

    public FileChangesFromFolder(Path walkRoot, String folderTo) throws IOException {
        this(walkRoot, folderTo, ACCEPT_ALL);
    }

    public FileChangesFromFolder(Path walkRoot,
                                 Predicate<Path> filter,
                                 FileAdaptor... fileAdaptors) throws IOException {
        this(walkRoot, StringUtils.EMPTY, filter, fileAdaptors);
    }

    public FileChangesFromFolder(Path walkRoot,
                                 String folderTo,
                                 Predicate<Path> filter,
                                 FileAdaptor... fileAdaptors) throws IOException {
        this.walkRoot = walkRoot;
        this.stream = Files.walk(walkRoot).filter(p -> !walkRoot.equals(p)).filter(Files::isRegularFile).filter(filter);
        this.folderTo = folderTo;
        this.fileAdaptors = Arrays.asList(fileAdaptors);
    }

    @Override
    public Iterator<FileItem> iterator() {
        return new Iterator<>() {
            private final Iterator<Path> it = stream.iterator();

            @Override
            public boolean hasNext() {
                return it.hasNext();
            }

            @Override
            public FileItem next() {
                try {
                    var path = it.next();
                    return new FileItem(folderTo + nameOf(path), open(path));
                } catch (RuntimeException e) {
                    throw e;
                } catch (Exception e) {
                    throw RuntimeExceptionWrapper.wrap(e);
                }
            }
        };
    }

    /**
     * Opens the file, as the first adaptor that accepts it changes it. The file taken before is closed: a file can be
     * read only while it is the file at hand.
     */
    private InputStream open(Path path) throws IOException {
        IOUtils.closeQuietly(opened);
        opened = null;
        InputStream is = read(path);
        for (var adaptor : fileAdaptors) {
            if (adaptor.accept(path)) {
                is = adaptor.apply(is);
                break;
            }
        }
        opened = is;
        return is;
    }

    /**
     * Opens the content of a file as it is stored. A subclass may limit or check what is read.
     */
    protected InputStream read(Path path) throws IOException {
        return Files.newInputStream(path);
    }

    /** The path of a file under the folder walked, starting with {@code /}, whatever the file system separates by. */
    private String nameOf(Path path) {
        var name = new StringBuilder();
        for (var segment : walkRoot.relativize(path)) {
            name.append('/').append(segment);
        }
        return name.toString();
    }

    @Override
    public void close() {
        IOUtils.closeQuietly(opened);
        opened = null;
        stream.close();
    }
}
