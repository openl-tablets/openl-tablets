package org.openl.rules.xls.merge;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

/**
 * @author Yury Molchan
 */
class XlsWorkbookMergerStreamsTest {

    @Test
    void closesEveryRevisionWhenThereIsNothingToMerge() throws IOException {
        var workbook = workbook();
        var our = new TrackedStream(workbook);
        var their = new TrackedStream(workbook);
        var base = new TrackedStream(workbook);
        var output = new ByteArrayOutputStream();
        try (var merger = XlsWorkbookMerger.create(new ByteArrayInputStream(workbook),
                new ByteArrayInputStream(workbook),
                new ByteArrayInputStream(workbook))) {
            var diff = merger.getDiffResult();
            assertFalse(diff.hasChangesToMerge());

            XlsWorkbookMerger.merge(base, our, their, diff, output);
        }

        assertArrayEquals(workbook, output.toByteArray(), "OUR revision is taken as it is");
        assertTrue(our.closed, "OUR revision is left open");
        assertTrue(their.closed, "THEIR revision is left open");
        assertTrue(base.closed, "BASE revision is left open");
    }

    private static byte[] workbook() throws IOException {
        try (var book = new XSSFWorkbook(); var bytes = new ByteArrayOutputStream()) {
            book.createSheet("Rules").createRow(0).createCell(0).setCellValue("Rate");
            book.write(bytes);
            return bytes.toByteArray();
        }
    }

    private static final class TrackedStream extends ByteArrayInputStream {
        private boolean closed;

        private TrackedStream(byte[] content) {
            super(content);
        }

        @Override
        public void close() throws IOException {
            closed = true;
            super.close();
        }
    }
}
