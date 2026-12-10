package org.openl.rules.maven.migration;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class GroovySourcesIOTest {

    @TempDir
    Path folder;

    @ParameterizedTest
    @ValueSource(strings = {"UTF-8", "windows-1252"})
    void rewritesAFileKeepingTheBytesOfItsOtherText(String encoding) throws IOException {
        var charset = Charset.forName(encoding);
        var script = folder.resolve("Service.groovy");
        Files.writeString(script, "// Café service\nimport javax.inject.Inject\n", charset);

        var changed = GroovySourcesIO.rewrite(folder, GroovyJakartaMigrator::migrate);

        assertEquals(List.of(script), changed);
        assertArrayEquals("// Café service\nimport jakarta.inject.Inject\n".getBytes(charset),
                Files.readAllBytes(script));
    }

    @ParameterizedTest
    @ValueSource(strings = {"UTF-8", "windows-1252"})
    void leavesAFileThatNeedsNoChange(String encoding) throws IOException {
        var script = folder.resolve("Service.groovy");
        var bytes = "// Café service\nimport jakarta.inject.Inject\n".getBytes(Charset.forName(encoding));
        Files.write(script, bytes);

        var changed = GroovySourcesIO.rewrite(folder, GroovyJakartaMigrator::migrate);

        assertEquals(List.of(), changed);
        assertArrayEquals(bytes, Files.readAllBytes(script));
    }
}
