package org.openl.rules.repository.aws;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;

import lombok.RequiredArgsConstructor;
import lombok.experimental.Delegate;

import org.openl.util.IOUtils;

/**
 * The purpose of this class, is to drain S3 input stream before closing it. It's required, because not all bytes are
 * read by {@link java.util.zip.ZipInputStream} which leads abnormal connection aborting and logs spamming
 */
@RequiredArgsConstructor
class DrainableInputStream extends InputStream {

    @Delegate(excludes = Closeable.class)
    private final InputStream delegate;

    @Override
    @SuppressWarnings("StatementWithEmptyBody")
    public void close() {
        try {
            while (delegate.read() > -1) {
                // make sure that stream was fully read
            }
        } catch (IOException ignored) {
            // safe to ignore: stream will be closed in finally block regardless
        } finally {
            IOUtils.closeQuietly(delegate);
        }
    }
}
