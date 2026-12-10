package org.openl.rules.webstudio.web.repository.upload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;

import org.openl.rules.common.ProjectException;
import org.openl.rules.repository.api.Repository;
import org.openl.rules.webstudio.web.repository.upload.zip.ZipCharsetDetector;
import org.openl.rules.workspace.uw.UserWorkspace;

/**
 * A project created from a ZIP archive.
 *
 * @author Yury Molchan
 */
class ZipFileProjectCreatorTest {

    /** The signature of an entry of the central directory, the part of an archive the sizes are read from. */
    private static final int CENTRAL_ENTRY = 0x02014b50;
    private static final int UNCOMPRESSED_SIZE_OFFSET = 24;

    @Test
    void refusesAFileOverTheLimitNamingTheLimit() throws Exception {
        var archive = archiveClaimingSize("rules/Main.xlsx", Integer.MAX_VALUE);
        var creator = new ZipFileProjectCreator(mock(Repository.class),
                "project.zip",
                new ByteArrayInputStream(archive),
                "Project",
                "",
                mock(UserWorkspace.class),
                "Create Project",
                path -> true,
                new ZipCharsetDetector(new String[]{"UTF-8"}, path -> true),
                Map.of());
        try (var builders = mockConstruction(ZipRulesProjectBuilder.class)) {
            var refused = assertThrows(ProjectException.class, creator::getProjectBuilder);

            assertEquals("Size of the file rules/Main.xlsx is more than 1000 MB.", refused.getMessage());
        } finally {
            creator.destroy();
        }
    }

    @Test
    void deletesTheUploadOfAnEmptyArchive() throws Exception {
        var empty = new ByteArrayOutputStream();
        new ZipOutputStream(empty).close();
        var upload = "empty-" + UUID.randomUUID();

        var refused = assertThrows(IOException.class, () -> new ZipFileProjectCreator(mock(Repository.class),
                upload,
                new ByteArrayInputStream(empty.toByteArray()),
                "Project",
                "",
                mock(UserWorkspace.class),
                "Create Project",
                path -> true,
                new ZipCharsetDetector(new String[]{"UTF-8"}, path -> true),
                Map.of()));

        assertEquals("Cannot create a project from the given file. Zip file is empty.", refused.getMessage());
        try (var left = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            assertFalse(left.anyMatch(file -> file.getFileName().toString().startsWith(upload)));
        }
    }

    /** An archive of one small file whose central directory claims the file is of the given size. */
    private static byte[] archiveClaimingSize(String name, int size) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry(name));
            zip.write(new byte[]{1, 2, 3});
            zip.closeEntry();
        }
        var buffer = ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        for (var i = 0; i + 4 <= buffer.limit(); i++) {
            if (buffer.getInt(i) == CENTRAL_ENTRY) {
                buffer.putInt(i + UNCOMPRESSED_SIZE_OFFSET, size);
            }
        }
        return buffer.array();
    }
}
