package org.openl.rules.repository.folder;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import lombok.RequiredArgsConstructor;

import org.openl.rules.repository.api.FileItem;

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
             * missing from the project.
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

}
