package org.openl.rules.repository.api;

import java.util.Iterator;
import java.util.function.UnaryOperator;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
@Getter
public class ConflictResolveData implements AdditionalData<ConflictResolveData> {
    private final String commitToMerge;
    private final Iterable<FileItem> resolvedFiles;
    private final String mergeMessage;

    @Override
    public ConflictResolveData convertPaths(final UnaryOperator<String> converter) {
        Iterable<FileItem> convertedFolders = () -> new Iterator<>() {
            private final Iterator<FileItem> delegate = resolvedFiles.iterator();

            @Override
            public boolean hasNext() {
                return delegate.hasNext();
            }

            @Override
            public FileItem next() {
                var oldPath = delegate.next();
                // A copy: the files are the caller's, and are read again when the paths are converted once more
                var data = oldPath.getData().renamed(converter.apply(oldPath.getData().getName()));
                return new FileItem(data, oldPath.getStream());
            }

            @Override
            public void remove() {
                throw new UnsupportedOperationException("Remove is not supported");
            }
        };
        return new ConflictResolveData(commitToMerge, convertedFolders, mergeMessage);
    }
}
