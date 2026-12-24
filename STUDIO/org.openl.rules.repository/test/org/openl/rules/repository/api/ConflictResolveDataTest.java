package org.openl.rules.repository.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Tests the conversion of the paths of the files a conflict is resolved with.
 *
 * @author Yury Molchan
 */
class ConflictResolveDataTest {

    @Test
    void convertsThePathsOfTheResolvedFilesAndLeavesTheFilesOfTheCallerAsTheyAre() {
        var stream = new ByteArrayInputStream(new byte[0]);
        var file = new FileItem("DESIGN/Rates/rules.xml", stream);
        var resolved = new ConflictResolveData("commit", List.of(file), "Merge");

        var converted = resolved.convertPaths(path -> path.replace("DESIGN/Rates", "rules/rates"));

        assertEquals("commit", converted.getCommitToMerge());
        assertEquals("Merge", converted.getMergeMessage());
        // Read twice, as a repository that tries a merge again does
        for (int i = 0; i < 2; i++) {
            var item = converted.getResolvedFiles().iterator().next();
            assertEquals("rules/rates/rules.xml", item.getData().getName());
            assertSame(stream, item.getStream());
        }
        assertEquals("DESIGN/Rates/rules.xml", file.getData().getName());
    }

    @Test
    void aRenamedCopyTellsEverythingElseAsTheDataDoes() {
        var data = new FileData();
        data.setName("DESIGN/Rates");
        data.setSize(42);
        data.setAuthor(new UserInfo("author"));
        data.setComment("comment");
        data.setModifiedAt(new Date(1000));
        data.setVersion("version");
        data.setDeleted(true);
        data.setBranch("branch");
        data.setUniqueId("id");
        data.setPath(Path.of("file"));
        data.setTechnicalRevision(true);
        var resolved = new ConflictResolveData("commit", List.of(), "Merge");
        data.addAdditionalData(resolved);

        var copy = data.renamed("rules/rates");

        assertEquals("rules/rates", copy.getName());
        assertEquals("DESIGN/Rates", data.getName());
        assertEquals(42, copy.getSize());
        assertSame(data.getAuthor(), copy.getAuthor());
        assertEquals("comment", copy.getComment());
        assertEquals(new Date(1000), copy.getModifiedAt());
        assertEquals("version", copy.getVersion());
        assertTrue(copy.isDeleted());
        assertEquals("branch", copy.getBranch());
        assertEquals("id", copy.getUniqueId());
        assertEquals(Path.of("file"), copy.getPath());
        assertTrue(copy.isTechnicalRevision());
        assertSame(resolved, copy.getAdditionalData(ConflictResolveData.class));
    }
}
