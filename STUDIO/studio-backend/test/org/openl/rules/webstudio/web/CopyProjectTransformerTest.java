package org.openl.rules.webstudio.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;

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
}
