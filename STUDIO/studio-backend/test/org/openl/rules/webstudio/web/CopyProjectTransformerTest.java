package org.openl.rules.webstudio.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

import org.openl.rules.common.ProjectException;
import org.openl.rules.project.model.ProjectDescriptor;
import org.openl.rules.repository.api.FileItem;

/**
 * The files a project copy writes.
 *
 * @author Yury Molchan
 */
class CopyProjectTransformerTest {

    @Test
    void keepsTheTagsOfTheCopiedProject() throws IOException {
        var tags = new FileItem("tags.properties",
                new ByteArrayInputStream("Domain=Auto\n".getBytes(StandardCharsets.UTF_8)));
        var rules = new FileItem("rules/Main.xlsx", new ByteArrayInputStream(new byte[]{1, 2, 3}));

        var changes = new CopyProjectTransformer("Copy").transformChangedFiles(null, List.of(tags, rules));

        assertEquals(List.of("tags.properties", "rules/Main.xlsx"),
                changes.stream().map(file -> file.getData().getName()).toList());
        try (var content = changes.getFirst().getStream()) {
            assertEquals("Domain=Auto\n", new String(content.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @Test
    void namesTheProjectInItsDescriptor() throws Exception {
        var descriptor = stream("<project><name>Origin</name><modules/></project>");

        try (var renamed = CopyProjectTransformer.withProjectName(descriptor, "Copy")) {
            assertEquals("Copy", ProjectDescriptor.read(renamed).getName());
        }
    }

    @Test
    void leavesAnUnreadableDescriptorAsItIs() throws Exception {
        var closed = new AtomicBoolean();
        var descriptor = new ByteArrayInputStream("<project>".getBytes(StandardCharsets.UTF_8)) {
            @Override
            public void close() throws IOException {
                closed.set(true);
                super.close();
            }
        };

        try (var result = CopyProjectTransformer.withProjectName(descriptor, "Copy")) {
            assertEquals("<project>", new String(result.readAllBytes(), StandardCharsets.UTF_8));
        }
        assertTrue(closed.get());
    }

    @Test
    void aDescriptorThatCannotBeReadFailsTheCopy() {
        var broken = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("Broken stream.");
            }
        };

        var e = assertThrows(ProjectException.class, () -> CopyProjectTransformer.withProjectName(broken, "Copy"));
        assertEquals("Broken stream.", e.getMessage());
    }

    private static InputStream stream(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
