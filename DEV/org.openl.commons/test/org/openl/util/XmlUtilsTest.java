package org.openl.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class XmlUtilsTest {

    @Test
    void evaluatesThePathOnTheDocument() {
        var xml = "<project><name> Claim  Rules </name><modules/></project>";
        assertEquals(" Claim  Rules ", XmlUtils.evaluate(stream(xml), "/project/name"));
        assertEquals("Claim Rules", XmlUtils.evaluate(stream(xml), "normalize-space(/project/name)"));
    }

    @Test
    void aPathThatSelectsNothingGivesEmptyText() {
        assertEquals("", XmlUtils.evaluate(stream("<project/>"), "/project/name"));
    }

    @Test
    void contentThatIsNotWellFormedGivesNull() {
        assertNull(XmlUtils.evaluate(stream("<project><name>Claim</project>"), "/project/name"));
        assertNull(XmlUtils.evaluate(stream(""), "/project/name"));
    }

    @Test
    void anUnreadableStreamGivesNull() {
        var broken = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("Broken stream.");
            }
        };
        assertNull(XmlUtils.evaluate(broken, "/project/name"));
    }

    @Test
    void anInvalidExpressionGivesNull() {
        assertNull(XmlUtils.evaluate(stream("<project/>"), "/project/["));
    }

    @Test
    void anExternalEntityIsNotLoaded(@TempDir Path tempDir) throws IOException {
        var secret = Files.writeString(tempDir.resolve("secret.txt"), "secret");
        var xml = """
                <?xml version="1.0"?>
                <!DOCTYPE project [<!ENTITY secret SYSTEM "%s">]>
                <project><name>&secret;</name></project>
                """.formatted(secret.toUri());
        assertNull(XmlUtils.evaluate(stream(xml), "/project/name"));
    }

    @Test
    void aDocumentTypeGivesNull() {
        var xml = """
                <?xml version="1.0"?>
                <!DOCTYPE project [<!ENTITY claim "Claim">]>
                <project><name>&claim;</name></project>
                """;
        assertNull(XmlUtils.evaluate(stream(xml), "/project/name"));
        assertNull(XmlUtils.evaluate(stream("<!DOCTYPE project><project><name>Claim</name></project>"), "/project"));
    }

    private static InputStream stream(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
