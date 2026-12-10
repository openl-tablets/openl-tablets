package org.openl.rules.repository.aws;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

import org.junit.jupiter.api.Test;

/**
 * A response stream of S3 is read to its end before it is closed.
 *
 * @author Yury Molchan
 */
class DrainableInputStreamTest {

    @Test
    void closingReadsTheRestAndClosesTheResponse() throws IOException {
        var response = new Response(new ByteArrayInputStream(new byte[100_000]));
        try (var stream = new DrainableInputStream(response)) {
            assertEquals(0, stream.read());
        }

        assertEquals(-1, response.read());
        assertTrue(response.closed);
    }

    @Test
    void aFailedReadStillClosesTheResponse() {
        var response = new Response(InputStream.nullInputStream()) {
            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                throw new IOException("The connection is reset.");
            }
        };

        new DrainableInputStream(response).close();

        assertTrue(response.closed);
    }

    private static class Response extends FilterInputStream {
        boolean closed;

        Response(InputStream in) {
            super(in);
        }

        @Override
        public void close() throws IOException {
            closed = true;
            super.close();
        }
    }
}
