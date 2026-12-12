package org.openl.rules.ruleservice.storelogdata;

import java.io.IOException;
import java.io.OutputStream;

import org.apache.cxf.io.CachedOutputStream;

/**
 * Buffers the response body instead of streaming it through.
 *
 * <p>
 * Every byte written is held back until {@link #copyCacheToFlowThroughStream()} releases it to the target stream.
 * This keeps the response from reaching the client before synchronous store-log-data has finished.
 *
 * <p>
 * {@link org.apache.cxf.io.CacheAndWriteOutputStream} writes to the target stream immediately and is used instead
 * whenever no synchronous logging is configured.
 */
// CachedOutputStream compares the buffer it writes to, which belongs to one stream only.
@SuppressWarnings("java:S2160")
class CacheAndWriteOutputStream extends CachedOutputStream {

    private final OutputStream flowThroughStream;

    public CacheAndWriteOutputStream(OutputStream stream) {
        if (stream == null) {
            throw new IllegalArgumentException("Stream may not be null");
        }
        flowThroughStream = stream;
    }

    /**
     * Writes the cached body to the target stream and closes it. Called before the cache is reset.
     */
    void copyCacheToFlowThroughStream() throws IOException {
        writeCacheTo(flowThroughStream);
        flowThroughStream.close();
    }
}
