package org.openl.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class IOUtilsTest {

    @Test
    void copyAndCloseCopiesTheBytesAndClosesBothStreams() throws IOException {
        var input = new ClosingInput("content".getBytes(StandardCharsets.UTF_8));
        var output = new ClosingOutput();

        IOUtils.copyAndClose(input, output);

        assertArrayEquals("content".getBytes(StandardCharsets.UTF_8), output.toByteArray());
        assertTrue(input.closed);
        assertTrue(output.closed);
    }

    @Test
    void copyAndCloseReportsBytesTheOutputFailsToWriteWhenClosed() {
        var input = new ClosingInput("content".getBytes(StandardCharsets.UTF_8));
        // The buffer holds the bytes until the stream is closed, and only then the write fails
        var output = new BufferedOutputStream(new OutputStream() {
            @Override
            public void write(int b) throws IOException {
                throw new IOException("No space left on device");
            }
        });

        var error = assertThrows(IOException.class, () -> IOUtils.copyAndClose(input, output));

        assertEquals("No space left on device", error.getMessage());
        assertTrue(input.closed);
    }

    @Test
    void copyAndCloseClosesBothStreamsWhenTheCopyFails() {
        var input = new ClosingInput(new byte[0]) {
            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                throw new IOException("Connection reset");
            }
        };
        var output = new ClosingOutput();

        var error = assertThrows(IOException.class, () -> IOUtils.copyAndClose(input, output));

        assertEquals("Connection reset", error.getMessage());
        assertTrue(input.closed);
        assertTrue(output.closed);
    }

    private static class ClosingInput extends FilterInputStream {
        boolean closed;

        ClosingInput(byte[] bytes) {
            super(new ByteArrayInputStream(bytes));
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    private static class ClosingOutput extends ByteArrayOutputStream {
        boolean closed;

        @Override
        public void close() {
            closed = true;
        }
    }
}
