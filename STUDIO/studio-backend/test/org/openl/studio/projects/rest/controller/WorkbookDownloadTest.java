package org.openl.studio.projects.rest.controller;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Checks that a workbook answered as a download leaves no temporary file behind.
 *
 * @author Yury Molchan
 */
class WorkbookDownloadTest {

    private static final String MEDIA_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final String CONTENT = "0123456789";

    /** No other download shares the name, so the temporary files found by it are those of the test. */
    private final String name = "download-" + UUID.randomUUID();

    @Test
    void theWorkbookIsStreamedAndItsFileDeletedOnceItIsRead() throws IOException {
        var content = "workbook".getBytes(StandardCharsets.UTF_8);

        var answer = WorkbookDownload.of(name + ".xlsx", MEDIA_TYPE, output -> output.write(content));

        assertEquals(content.length, answer.getHeaders().getContentLength());
        assertEquals(MEDIA_TYPE, answer.getHeaders().getFirst(HttpHeaders.CONTENT_TYPE));
        assertTrue(answer.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION).contains(name + ".xlsx"));
        try (var body = answer.getBody().getInputStream()) {
            assertArrayEquals(content, body.readAllBytes());
        }
        assertEquals(List.of(), temporaryFiles());
    }

    @Test
    void theFileOfAWorkbookThatFailsToBeWrittenIsDeleted() throws IOException {
        var failure = new IllegalStateException("No results");

        var thrown = assertThrows(IllegalStateException.class,
                () -> WorkbookDownload.of(name + ".xlsx", MEDIA_TYPE, output -> {
                    throw failure;
                }));

        assertSame(failure, thrown);
        assertEquals(List.of(), temporaryFiles());
    }

    @Test
    void theFileOfAWorkbookThatDiesWithAnErrorIsDeleted() throws IOException {
        var failure = new StackOverflowError("Too deep");

        var thrown = assertThrows(StackOverflowError.class,
                () -> WorkbookDownload.of(name + ".xlsx", MEDIA_TYPE, output -> {
                    throw failure;
                }));

        assertSame(failure, thrown);
        assertEquals(List.of(), temporaryFiles());
    }

    @Test
    void aRangeRequestGetsTheWholeWorkbook() throws Exception {
        var mockMvc = MockMvcBuilders.standaloneSetup(new Downloads()).build();

        var response = mockMvc
                .perform(get("/workbook").param("name", name + ".xlsx").header(HttpHeaders.RANGE, "bytes=5-7,0-2"))
                .andReturn()
                .getResponse();

        assertEquals(200, response.getStatus());
        assertNull(response.getHeader(HttpHeaders.ACCEPT_RANGES));
        assertEquals(String.valueOf(CONTENT.length()), response.getHeader(HttpHeaders.CONTENT_LENGTH));
        assertEquals(CONTENT, response.getContentAsString());
        assertEquals(List.of(), temporaryFiles());
    }

    /** Answers a workbook the way the controllers of the results do. */
    @RestController
    static class Downloads {

        @GetMapping("/workbook")
        ResponseEntity<Resource> workbook(@RequestParam("name") String name) throws IOException {
            return WorkbookDownload.of(name,
                    MEDIA_TYPE,
                    output -> output.write(CONTENT.getBytes(StandardCharsets.UTF_8)));
        }
    }

    private List<Path> temporaryFiles() throws IOException {
        try (var files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.filter(file -> file.getFileName().toString().startsWith(name)).toList();
        }
    }
}
