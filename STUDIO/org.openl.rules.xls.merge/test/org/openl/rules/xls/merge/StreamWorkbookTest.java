package org.openl.rules.xls.merge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * @author Yury Molchan
 */
class StreamWorkbookTest {

    @Test
    void deletesTheCopyOfAStreamThatIsNoWorkbook() throws IOException {
        var before = copies();
        var notAWorkbook = new ByteArrayInputStream("not a workbook".getBytes(StandardCharsets.UTF_8));

        assertThrows(IOException.class, () -> new StreamWorkbook(notAWorkbook, true));

        assertEquals(before, copies());
    }

    private static List<Path> copies() throws IOException {
        try (var files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.filter(file -> file.getFileName().toString().startsWith("source.xls")).sorted().toList();
        }
    }
}
