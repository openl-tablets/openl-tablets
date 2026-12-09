package org.openl.rules.maven;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.maven.model.Build;
import org.apache.maven.model.Dependency;
import org.apache.maven.model.Model;
import org.apache.maven.model.Plugin;
import org.apache.maven.project.MavenProject;
import org.codehaus.plexus.util.xml.Xpp3Dom;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The deployment BOM predicts the {@code *-deployment.zip} that {@code openl:package} builds.
 *
 * @author Yury Molchan
 */
class PrepareDeploymentBomMojoTest {

    private static final String EMPTY_PUBLISHERS = "<rules-deploy><publishers/></rules-deploy>";

    @Test
    void emptyPublishersOfAClassicModuleAreRead(@TempDir Path basedir) throws IOException {
        var sources = Files.createDirectories(basedir.resolve("src/main/openl"));
        Files.writeString(sources.resolve("rules.xml"), "<project><name>classic</name></project>");
        Files.writeString(sources.resolve("rules-deploy.xml"), EMPTY_PUBLISHERS);

        assertFalse(PrepareDeploymentBomMojo.isDeployable(member(basedir)));
    }

    @Test
    void emptyPublishersOfAPomlessProjectAreRead(@TempDir Path basedir) throws IOException {
        Files.writeString(basedir.resolve("rules.xml"), "<project><name>pomless</name></project>");
        Files.writeString(basedir.resolve("rules-deploy.xml"), EMPTY_PUBLISHERS);

        assertFalse(PrepareDeploymentBomMojo.isDeployable(member(basedir)));
    }

    @Test
    void emptyPublishersInTheConfiguredSourceDirectoryAreRead(@TempDir Path basedir) throws IOException {
        var sources = Files.createDirectories(basedir.resolve("rules"));
        Files.writeString(sources.resolve("rules.xml"), "<project><name>custom</name></project>");
        Files.writeString(sources.resolve("rules-deploy.xml"), EMPTY_PUBLISHERS);
        var member = member(basedir);
        var configuration = new Xpp3Dom("configuration");
        var sourceDirectory = new Xpp3Dom("sourceDirectory");
        sourceDirectory.setValue(sources.toString());
        configuration.addChild(sourceDirectory);
        var plugin = new Plugin();
        plugin.setGroupId(OpenLPackagings.PLUGIN_GROUP_ID);
        plugin.setArtifactId(OpenLPackagings.PLUGIN_ARTIFACT_ID);
        plugin.setConfiguration(configuration);
        member.getBuild().addPlugin(plugin);

        assertFalse(PrepareDeploymentBomMojo.isDeployable(member));
    }

    @Test
    void projectWithPublishersIsDeployable(@TempDir Path basedir) throws IOException {
        var sources = Files.createDirectories(basedir.resolve("src/main/openl"));
        Files.writeString(sources.resolve("rules.xml"), "<project><name>classic</name></project>");

        assertTrue(PrepareDeploymentBomMojo.isDeployable(member(basedir)));
    }

    @Test
    void openLDependencyOfTestsGivesNoDeploymentArtifact(@TempDir Path basedir) {
        var member = member(basedir);
        member.getModel().addDependency(zipDependency("test"));
        member.getModel().addDependency(zipDependency("provided"));

        assertFalse(new PrepareDeploymentBomMojo().hasDeclaredOpenLDep(member));
    }

    @Test
    void openLDependencyOfTheRuntimeGivesADeploymentArtifact(@TempDir Path basedir) {
        var compile = member(basedir);
        compile.getModel().addDependency(zipDependency(null));
        var runtime = member(basedir);
        runtime.getModel().addDependency(zipDependency("runtime"));

        assertTrue(new PrepareDeploymentBomMojo().hasDeclaredOpenLDep(compile));
        assertTrue(new PrepareDeploymentBomMojo().hasDeclaredOpenLDep(runtime));
    }

    private static MavenProject member(Path basedir) {
        var model = new Model();
        model.setArtifactId("member");
        model.setPackaging(OpenLPackagings.OPENL_PACKAGING);
        var build = new Build();
        build.setSourceDirectory(basedir.resolve("src/main/java").toString());
        model.setBuild(build);
        var member = new MavenProject(model);
        member.setFile(basedir.resolve("pom.xml").toFile());
        return member;
    }

    private static Dependency zipDependency(String scope) {
        var dependency = new Dependency();
        dependency.setGroupId("com.example");
        dependency.setArtifactId("domain-" + scope);
        dependency.setVersion("1.0");
        dependency.setType(OpenLPackagings.ZIP_DEPENDENCY_TYPE);
        dependency.setScope(scope);
        return dependency;
    }
}
