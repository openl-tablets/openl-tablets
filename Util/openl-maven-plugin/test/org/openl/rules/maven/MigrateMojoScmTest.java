package org.openl.rules.maven;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.apache.maven.model.Model;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugin.descriptor.PluginDescriptor;
import org.apache.maven.project.MavenProject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The commits of {@code openl:migrate} need an SCM connection.
 *
 * @author Yury Molchan
 */
class MigrateMojoScmTest {

    private static final String RULES_XML = """
            <project>
                <name>scm</name>
                <comment></comment>
            </project>
            """;

    @Test
    void failsBeforeChangingFilesWithoutScmConnection(@TempDir Path folder) throws Exception {
        var rulesXml = Files.writeString(folder.resolve("rules.xml"), RULES_XML);
        var mojo = mojo(folder);

        var failure = assertThrows(MojoFailureException.class, () -> mojo.execute(folder.toString(), false));

        assertTrue(failure.getMessage().contains("scmConnection"), failure.getMessage());
        assertEquals(RULES_XML, Files.readString(rulesXml), "no migrator may change a file that it cannot commit");
    }

    private static MigrateMojo mojo(Path folder) throws ReflectiveOperationException {
        var mojo = new MigrateMojo();
        var model = new Model();
        model.setArtifactId("scm");
        var project = new MavenProject(model);
        project.setFile(folder.resolve("pom.xml").toFile());
        mojo.project = project;
        mojo.plugin = new PluginDescriptor();
        setField(mojo, "classpath", List.of());
        setField(mojo, "migrators", List.of("config.empty-tag"));
        setField(mojo, "dryRun", false);
        return mojo;
    }

    private static void setField(Object target, String name, Object value) throws ReflectiveOperationException {
        var field = MigrateMojo.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
