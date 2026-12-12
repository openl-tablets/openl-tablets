package org.openl.rules.repository.aws;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

import org.openl.util.IOUtils;

/**
 * The purpose of this class, is to drain S3 input stream before closing it. It's required, because not all bytes are
 * read by {@link java.util.zip.ZipInputStream} which leads abnormal connection aborting and logs spamming
 */
class DrainableInputStream extends FilterInputStream {

    DrainableInputStream(InputStream delegate) {
        super(delegate);
    }

    @Override
    public void close() {
        try {
            // Read in blocks: a byte at a time goes through every layer of the response stream for each byte
            in.transferTo(OutputStream.nullOutputStream());
        } catch (IOException ignored) {
            // safe to ignore: stream will be closed in finally block regardless
        } finally {
            IOUtils.closeQuietly(in);
        }
    }
}
