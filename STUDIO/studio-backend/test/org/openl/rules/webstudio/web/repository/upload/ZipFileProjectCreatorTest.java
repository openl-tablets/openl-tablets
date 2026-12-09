package org.openl.rules.webstudio.web.repository.upload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;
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
