package org.openl.rules.maven;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class SyncVersionsMojoTest {

    @ParameterizedTest
    @ValueSource(strings = {"UTF-8", "windows-1252"})
    void rewritesAFileKeepingTheBytesOfItsOtherText(String encoding, @TempDir Path folder) throws Exception {
        var charset = Charset.forName(encoding);
        var rulesXml = folder.resolve("rules.xml");
        var xml = """
                <?xml version="1.0" encoding="%s"?>
                <project>
                    <name>Café</name>
                    <dependencies>
                        <dependency>
                            <name>core</name>
                            <mavenArtifact>com.example.domain:core:%s</mavenArtifact>
                        </dependency>
                    </dependencies>
                </project>
                """;
        Files.writeString(rulesXml, xml.formatted(encoding, "99.99.99"), charset);

        var changed = SyncVersionsMojo.syncFile(rulesXml, Map.of("com.example.domain:core", "0.0.0"), Map.of());

        assertEquals(1, changed);
        assertEquals(xml.formatted(encoding, "0.0.0"), Files.readString(rulesXml, charset));
    }

    @Test
    void rewritesManagedZipPlaceholderToManagedVersion() {
        var xml = """
                <project>
                    <dependencies>
                        <dependency>
                            <name>core</name>
                            <mavenArtifact>com.example.domain:core:99.99.99</mavenArtifact>
                        </dependency>
                    </dependencies>
                </project>
                """;

        var result = SyncVersionsMojo.sync(xml, Map.of("com.example.domain:core", "0.0.0"), Map.of());

        assertEquals(1, result.changed());
        assertTrue(result.content().contains("<mavenArtifact>com.example.domain:core:0.0.0</mavenArtifact>"));
        assertFalse(result.content().contains("99.99.99"));
    }

    @ParameterizedTest(name = "{0} with {1}:{2} managed")
    @CsvSource(delimiter = '|', textBlock = """
            # unmanaged coordinate
            <mavenArtifact>org.apache.commons:commons-text:jar:1.15.0</mavenArtifact> | com.example.domain:core | 0.0.0
            # already in sync
            <mavenArtifact>com.example:lib:jar:2.0.0</mavenArtifact>                  | com.example:lib         | 2.0.0
            # malformed coordinate
            <mavenArtifact>not-a-coordinate</mavenArtifact>                           | whatever                | 1.0.0
            """)
    void leavesContentUntouched(String xml, String managedArtifact, String managedVersion) {
        var result = SyncVersionsMojo.sync(xml, Map.of(managedArtifact, managedVersion), Map.of());

        assertEquals(0, result.changed());
        assertEquals(xml, result.content());
    }

    @Test
    void preservesJarTypeWhenSyncingFourSegmentCoordinate() {
        var xml = "<mavenArtifact>com.example:lib:jar:1.0.0</mavenArtifact>";

        var result = SyncVersionsMojo.sync(xml, Map.of("com.example:lib", "2.0.0"), Map.of());

        assertEquals(1, result.changed());
        assertEquals("<mavenArtifact>com.example:lib:jar:2.0.0</mavenArtifact>", result.content());
    }

    @Test
    void preservesTypeAndClassifierWhenSyncingFiveSegmentCoordinate() {
        var xml = "<mavenArtifact>com.example:lib:jar:tests:1.0.0</mavenArtifact>";

        var result = SyncVersionsMojo.sync(xml, Map.of("com.example:lib", "2.0.0"), Map.of());

        assertEquals(1, result.changed());
        assertEquals("<mavenArtifact>com.example:lib:jar:tests:2.0.0</mavenArtifact>", result.content());
    }

    @Test
    void syncsOnlyManagedEntriesAmongMany() {
        var xml = """
                <dependencies>
                    <dependency><mavenArtifact>com.example.domain:core:99.99.99</mavenArtifact></dependency>
                    <dependency><mavenArtifact>org.apache.commons:commons-text:jar:1.15.0</mavenArtifact></dependency>
                    <dependency><mavenArtifact>com.example:lib:jar:1.0.0</mavenArtifact></dependency>
                </dependencies>
                """;
        var managed = Map.of(
                "com.example.domain:core", "0.0.0",
                "com.example:lib", "2.0.0");

        var result = SyncVersionsMojo.sync(xml, managed, Map.of());

        assertEquals(2, result.changed());
        assertTrue(result.content().contains("com.example.domain:core:0.0.0"));
        assertTrue(result.content().contains("com.example:lib:jar:2.0.0"));
        assertTrue(result.content().contains("org.apache.commons:commons-text:jar:1.15.0"),
                "an unmanaged entry sandwiched between managed ones must survive verbatim");
    }

    @Test
    void preservesSurroundingFormattingAndComments() {
        var xml = """
                <project>
                    <!-- keep me -->
                    <dependencies>
                        <dependency>
                            <name>core</name>
                            <mavenArtifact>com.example.domain:core:99.99.99</mavenArtifact>
                        </dependency>
                    </dependencies>
                </project>
                """;

        var result = SyncVersionsMojo.sync(xml, Map.of("com.example.domain:core", "0.0.0"), Map.of());

        assertTrue(result.content().contains("<!-- keep me -->"));
        assertTrue(result.content().contains("<name>core</name>"));
        assertTrue(result.content().trim().startsWith("<project>"));
    }

    @Test
    void rewritesReactorSiblingPlaceholderToReactorVersion() {
        var xml = "<mavenArtifact>com.example.domain:core:99.99.99</mavenArtifact>";

        // Not managed, but a reactor OpenL artefact — the reactor version wins over the placeholder.
        var result = SyncVersionsMojo.sync(xml, Map.of(), Map.of("com.example.domain:core", "3.5-SNAPSHOT"));

        assertEquals(1, result.changed());
        assertEquals("<mavenArtifact>com.example.domain:core:3.5-SNAPSHOT</mavenArtifact>", result.content());
    }

    @Test
    void managedVersionWinsOverReactorVersion() {
        var xml = "<mavenArtifact>com.example.domain:core:99.99.99</mavenArtifact>";

        var result = SyncVersionsMojo.sync(xml,
                Map.of("com.example.domain:core", "0.0.0"),
                Map.of("com.example.domain:core", "3.5-SNAPSHOT"));

        assertEquals(1, result.changed());
        assertEquals("<mavenArtifact>com.example.domain:core:0.0.0</mavenArtifact>", result.content(),
                "management is the explicit opt-out and wins over the reactor version");
    }

    @Test
    void doesNotApplyReactorVersionToJarCoordinate() {
        var xml = "<mavenArtifact>com.example:lib:jar:1.0.0</mavenArtifact>";

        // The GA is a reactor artefact, but a jar coordinate is a bundled lib — never reactor-versioned.
        var result = SyncVersionsMojo.sync(xml, Map.of(), Map.of("com.example:lib", "3.5-SNAPSHOT"));

        assertEquals(0, result.changed());
        assertEquals(xml, result.content());
    }

    @Test
    void leavesNonReactorNonManagedCoordinateUntouched() {
        var xml = "<mavenArtifact>org.apache.commons:commons-text:1.15.0</mavenArtifact>";

        // Reactor index is non-empty but does not contain this GA — the external coordinate stays put.
        var result = SyncVersionsMojo.sync(xml, Map.of(), Map.of("com.example.domain:core", "3.5-SNAPSHOT"));

        assertEquals(0, result.changed());
        assertEquals(xml, result.content());
    }
}
