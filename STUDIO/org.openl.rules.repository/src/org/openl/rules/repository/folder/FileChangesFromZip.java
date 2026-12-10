package org.openl.rules.repository.folder;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;

import lombok.RequiredArgsConstructor;

import org.openl.rules.repository.api.FileItem;

/**
 * The files of an archive, as changes to write into a repository folder.
 *
 * <p>Each file is named by its path in the archive, after the repository folder it is written to. The folders of the
 * archive are skipped.
 *
 * <p>A file whose path leaves that folder, an absolute one or one going up through {@code ..}, fails the walk as a
 * broken archive does: it is never written outside the folder.
 */
@RequiredArgsConstructor
public class FileChangesFromZip implements Iterable<FileItem> {
    private final ZipInputStream stream;
    private final String folderTo;

    @Override
    public Iterator<FileItem> iterator() {
        return new Iterator<>() {
            private ZipEntry entry;
            private boolean walked;

            @Override
            public boolean hasNext() {
                walkToTheNextFile();
                return entry != null;
            }

            @Override
            public FileItem next() {
                walkToTheNextFile();
                if (entry == null) {
                    throw new NoSuchElementException();
                }
                var name = entry.getName();
                // The archive is read no further until the next question is asked, so the stream stays on
                // the file this item is answered with.
                entry = null;
                walked = false;
                return new FileItem(folderTo + "/" + name, stream);
            }

            /**
             * Walks the archive on to the file it answers with next.
             *
             * <p>The file already walked to is kept until it is answered with, so that asking twice does not
             * read past it.
             *
             * <p>A broken archive fails the walk instead of ending it: its files that were not reached are not
             * missing from the project. A file whose path leaves the folder fails it too.
             */
            private void walkToTheNextFile() {
                if (walked) {
                    return;
                }
                walked = true;
                try {
                    do {
                        entry = stream.getNextEntry();
                    } while (entry != null && entry.isDirectory());
                    if (entry != null && leavesFolder(entry.getName())) {
                        throw new ZipException("The file '%s' of the archive leaves the folder '%s'."
                                .formatted(entry.getName(), folderTo));
                    }
                } catch (IOException e) {
                    entry = null;
                    throw new UncheckedIOException(e);
                }
            }

            @Override
            public void remove() {
                throw new UnsupportedOperationException("Remove is not supported");
            }
        };
    }

    /** Whether a path starts at the root or goes up a folder, with either separator. */
    private static boolean leavesFolder(String path) {
        var slashed = path.replace('\\', '/');
        return slashed.startsWith("/") || ("/" + slashed + "/").contains("/../");
    }
}
