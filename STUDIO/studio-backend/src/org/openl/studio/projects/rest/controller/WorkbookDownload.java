package org.openl.studio.projects.rest.controller;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;

import org.jspecify.annotations.NullMarked;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;

import org.openl.studio.common.utils.WebTool;
import org.openl.util.FileTool;
import org.openl.util.FileUtils;

/**
 * Answers a workbook as a download without holding it in memory.
 *
 * <p>The workbook is written into a temporary file that only the server reads, and the answer streams that file.
 * The file is deleted once the answer is sent, or at once when the workbook fails to be written, by an error
 * included.
 *
 * <p>The answer tells the length of the workbook and is not served by byte ranges: a request for a range gets the
 * whole workbook.
 *
 * @author Yury Molchan
 */
@NullMarked
final class WorkbookDownload {

    private WorkbookDownload() {
    }

    /**
     * Writes the workbook and answers it.
     *
     * @param fileName  the name the client saves the workbook under
     * @param mediaType the media type of the workbook
     * @param export    writes the workbook
     * @return the answer that streams the workbook
     * @throws IOException if the workbook cannot be written
     */
    static ResponseEntity<Resource> of(String fileName, String mediaType, Export export) throws IOException {
        var file = FileTool.createTempFile(FileUtils.getBaseName(fileName), "." + FileUtils.getExtension(fileName));
        var answered = false;
        try {
            try (var output = Files.newOutputStream(file)) {
                export.to(output);
            }
            var size = Files.size(file);
            // The plain resource of a stream is read once, from its start to its end, so no byte range is served.
            var body = new InputStreamResource(Files.newInputStream(file, StandardOpenOption.DELETE_ON_CLOSE));
            var answer = ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, WebTool.getContentDispositionValue(fileName))
                    .header(HttpHeaders.CONTENT_TYPE, mediaType)
                    .contentLength(size)
                    .<Resource>body(body);
            answered = true;
            return answer;
        } finally {
            if (!answered) {
                FileUtils.deleteQuietly(file);
            }
        }
    }

    /** Writes a workbook. */
    @FunctionalInterface
    interface Export {

        void to(OutputStream output) throws IOException;
    }
}
