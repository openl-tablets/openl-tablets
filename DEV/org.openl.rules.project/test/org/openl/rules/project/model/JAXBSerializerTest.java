package org.openl.rules.project.model;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JAXBSerializerTest {

    @TempDir
    Path folder;

    @Test
    void doesNotReadAFileAnExternalEntityNames() throws IOException {
        var secret = folder.resolve("secret.txt");
        Files.writeString(secret, "TOP-SECRET");
        var entity = "[<!ENTITY x SYSTEM \"" + secret.toUri() + "\">]>";

        assertNull(ProjectDescriptor.read(stream("<!DOCTYPE project " + entity + "<project><name>&x;</name></project>")));
        assertNull(RulesDeploy.read(stream(
                "<!DOCTYPE rules-deploy " + entity + "<rules-deploy><serviceName>&x;</serviceName></rules-deploy>")));
    }

    @Test
    void refusesADocumentType() {
        assertNull(ProjectDescriptor.read(stream("<!DOCTYPE project><project><name>Claims</name></project>")));
        assertNull(RulesDeploy.read(stream("<!DOCTYPE rules-deploy [<!ENTITY n 'rating'>]>"
                + "<rules-deploy><serviceName>&n;</serviceName></rules-deploy>")));
        assertEquals("Claims", ProjectDescriptor.read(stream("<project><name>Claims</name></project>")).getName());
    }

    @Test
    void refusesAnEntityThatExpandsWithoutLimit() {
        var bomb = new StringBuilder("<!DOCTYPE project [<!ENTITY a0 'lol'>");
        for (var i = 1; i < 10; i++) {
            bomb.append("<!ENTITY a").append(i).append(" '").append(("&a" + (i - 1) + ";").repeat(10)).append("'>");
        }
        bomb.append("]><project><name>&a9;</name></project>");

        assertNull(ProjectDescriptor.read(stream(bomb.toString())));
    }

    @Test
    void writesAnElementWithoutTheXmlDeclaration() {
        var deploy = new RulesDeploy();
        deploy.setServiceName("rating");

        var xml = new String(deploy.toBytes(), StandardCharsets.UTF_8);

        assertTrue(xml.startsWith("<rules-deploy>"), xml);
        assertTrue(xml.contains("    <serviceName>rating</serviceName>"), "the output is indented: " + xml);
        assertEquals("rating", RulesDeploy.read(stream(xml)).getServiceName());
    }

    @Test
    void skipsWhatIsWrittenBeforeTheFirstElement() throws IOException {
        var out = new ByteArrayOutputStream();
        try (var skipping = new JAXBSerializer.SkipUntilBracketOutputStream(out)) {
            skipping.write('\n');
            skipping.write(" \r\n<a".getBytes(StandardCharsets.UTF_8));
            skipping.write('>');
            skipping.write("text</a>".getBytes(StandardCharsets.UTF_8), 0, 8);
        }

        assertEquals("<a>text</a>", out.toString(StandardCharsets.UTF_8));
    }

    @Test
    void writesTheRestOfABlockThatHoldsTheFirstElement() throws IOException {
        var out = new ByteArrayOutputStream();
        try (var skipping = new JAXBSerializer.SkipUntilBracketOutputStream(out)) {
            var block = "xx\n<a/>tail".getBytes(StandardCharsets.UTF_8);
            skipping.write(block, 1, block.length - 1);
        }

        assertArrayEquals("<a/>tail".getBytes(StandardCharsets.UTF_8), out.toByteArray());
    }

    private static ByteArrayInputStream stream(String xml) {
        return new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));
    }
}
