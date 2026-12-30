package org.openl.rules.project.resolving;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.engine.OpenLCompileManager;
import org.openl.rules.project.model.Module;
import org.openl.rules.table.properties.ITableProperties;
import org.openl.util.ZipUtils;

class ResolvingStrategiesTest {

    @Test
    void testDescriptor() throws Exception {
        var strategy = new ProjectDescriptorBasedResolvingStrategy();
        var projectFolder = new File("test-resources/descriptor");
        assertTrue(strategy.isRulesProject(projectFolder.toPath()));

        var descriptor = strategy.resolveProject(projectFolder.toPath());
        assertNotNull(descriptor);

        assertEquals(1, descriptor.getModules().size());
        assertEquals(1, descriptor.getClasspath().size());

        var module = descriptor.getModules().getFirst();
        assertEquals("rules/Tutorial_1.xls", module.getRulesRootPath());
        assertTrue(module.getRulesPath().isAbsolute());
        assertTrue(module.getRulesPath().startsWith(projectFolder.toPath().toAbsolutePath()));

        var nonProjectFolder = new File("test-resources");
        assertFalse(strategy.isRulesProject(nonProjectFolder.toPath()));
    }

    @Test
    void testSimple() throws Exception {
        var resolvingStrategy = new SimpleXlsResolvingStrategy();
        var projectFolder = new File("test-resources/excel/");
        assertTrue(resolvingStrategy.isRulesProject(projectFolder.toPath()));
        var descriptor = resolvingStrategy.resolveProject(projectFolder.toPath());
        assertEquals(projectFolder.getName(), descriptor.getName());
        assertEquals(projectFolder.getCanonicalPath(), descriptor.getProjectFolder().toRealPath().toString());
        assertEquals(2, descriptor.getModules().size());
        var moduleFirst = descriptor.getModules().getFirst();
        assertEquals("Rules", moduleFirst.getName());
        assertEquals("Rules.xls", moduleFirst.getRulesRootPath());
        assertTrue(moduleFirst.getRulesPath().isAbsolute());
        assertTrue(moduleFirst.getRulesPath().startsWith(projectFolder.toPath().toAbsolutePath()));

        var moduleSecond = descriptor.getModules().get(1);
        assertEquals("Rules2", moduleSecond.getName());
        assertEquals("Rules2.xls", moduleSecond.getRulesRootPath());
        assertTrue(moduleSecond.getRulesPath().isAbsolute());
        assertTrue(moduleSecond.getRulesPath().startsWith(projectFolder.toPath().toAbsolutePath()));
    }

    @Test
    void workbooksOfOneNameGiveTheModuleOfTheFirstFileName(@TempDir Path projectFolder) throws Exception {
        for (var fileName : List.of("Rules.xlsx", "Rules.xlsm", "Rules.xls", "Other.xlsx", "Other.xlsm")) {
            Files.createFile(projectFolder.resolve(fileName));
        }

        var descriptor = new SimpleXlsResolvingStrategy().resolveProject(projectFolder);

        assertEquals(List.of("Other.xlsm", "Rules.xls"),
                descriptor.getModules().stream().map(Module::getRulesRootPath).toList());
        assertEquals(List.of("Other", "Rules"), descriptor.getModules().stream().map(Module::getName).toList());
    }

    @Test
    void testSimpleZip() throws Exception {
        Path projectZip = Path.of("test-resources/Tutorial 1%20+.zip");
        try (FileSystem fs = FileSystems.newFileSystem(ZipUtils.toJarURI(projectZip), Map.of())) {
            var zipRoot = fs.getPath("/");
            var resolvingStrategy = new SimpleXlsResolvingStrategy();
            assertTrue(resolvingStrategy.isRulesProject(zipRoot));

            var descriptor = resolvingStrategy.resolveProject(zipRoot);
            assertEquals("Tutorial 1%20+.zip", descriptor.getName());
            assertEquals(zipRoot, descriptor.getProjectFolder());
            assertEquals(1, descriptor.getModules().size());

            var module1 = descriptor.getModules().getFirst();
            assertEquals("Tutorial1 - Intro to Decision Tables", module1.getName());
            assertEquals("Tutorial1 - Intro to Decision Tables.xlsx", module1.getRulesRootPath());
            assertTrue(module1.getRulesPath().isAbsolute());
            assertTrue(module1.getRulesPath().startsWith(zipRoot));
        }
    }


    /**
     * A descriptor still being written is told by the file, the line and the reason, not by a
     * {@link NullPointerException} (EPBDS-17364).
     */
    @Test
    void aDescriptorStillBeingWrittenIsToldByItsFile(@TempDir Path projectFolder) throws Exception {
        var descriptor = projectFolder.resolve("rules.xml");
        Files.writeString(descriptor, "<?xml version=\"1.0\"?>\n<project>\n    <name>proj-d</name>\n");
        var strategy = new ProjectDescriptorBasedResolvingStrategy();

        var failure = assertThrows(InvalidProjectDescriptorException.class,
                () -> strategy.resolveProject(projectFolder));

        assertEquals("""
                Failed to parse 'rules.xml': line 4, column 1: \
                XML document structures must start and end within the same entity.""", failure.getMessage());
    }

    /** A descriptor deleted after the project was found is told by the file it was in (EPBDS-17364). */
    @Test
    void aDeletedDescriptorIsToldByItsFile(@TempDir Path projectFolder) {
        var strategy = new ProjectDescriptorBasedResolvingStrategy();

        var failure = assertThrows(InvalidProjectDescriptorException.class,
                () -> strategy.resolveProject(projectFolder));

        assertEquals("Project descriptor is not found. File 'rules.xml' is missed.", failure.getMessage());
    }

    @Test
    void manyWildcardsReportAMismatchWithoutDelayingProjectResolution(@TempDir Path projectFolder) throws Exception {
        var path = "a".repeat(50) + ".xlsx";
        var pattern = "*a*a*a*a*a*a*a*a*-%state%";
        Files.writeString(projectFolder.resolve("rules.xml"), """
                <project>
                    <name>Versions</name>
                    <modules>
                        <module>
                            <name>Main</name>
                            <rules-root path="%s"/>
                        </module>
                    </modules>
                    <properties-file-name-pattern>%s</properties-file-name-pattern>
                </project>
                """.formatted(path, pattern));

        var project = assertTimeout(Duration.ofSeconds(3),
                () -> new ProjectDescriptorBasedResolvingStrategy().resolveProject(projectFolder));

        assertEquals(Set.of("File '%s' does not match file name pattern '%s'.".formatted(path, pattern)),
                project.getModules().getFirst().getProperties().get(OpenLCompileManager.ADDITIONAL_WARN_MESSAGES_KEY));
    }

    /** A module that declares no path has no file to compile: it is left out with a warning, not with a failure. */
    @Test
    void aModuleWithoutPathIsSkippedWithAWarning(@TempDir Path projectFolder) throws Exception {
        Files.writeString(projectFolder.resolve("rules.xml"), """
                <project>
                    <name>skipping</name>
                    <modules>
                        <module>
                            <name>NoPath</name>
                        </module>
                        <module/>
                        <module>
                            <name>Main</name>
                            <rules-root path="Main.xlsx"/>
                        </module>
                    </modules>
                </project>
                """);

        var modules = new ProjectDescriptorBasedResolvingStrategy().resolveProject(projectFolder).getModules();

        assertEquals(List.of("Main"), modules.stream().map(Module::getName).toList());
        assertEquals(Set.of("Module 'NoPath' without 'rules-root' path in 'rules.xml' is skipped.",
                        "A module without 'rules-root' path in 'rules.xml' is skipped."),
                modules.getFirst().getProperties().get(OpenLCompileManager.ADDITIONAL_WARN_MESSAGES_KEY));
    }

    /** A module without path is skipped with a warning also beside a wildcard module. */
    @Test
    void aModuleWithoutPathIsSkippedBesideAWildcard(@TempDir Path projectFolder) throws Exception {
        Files.write(projectFolder.resolve("Main.xlsx"), new byte[0]);
        Files.writeString(projectFolder.resolve("rules.xml"), """
                <project>
                    <name>skipping</name>
                    <modules>
                        <module>
                            <name>NoPath</name>
                        </module>
                        <module>
                            <rules-root path="*.xlsx"/>
                        </module>
                    </modules>
                </project>
                """);

        var modules = new ProjectDescriptorBasedResolvingStrategy().resolveProject(projectFolder).getModules();

        assertEquals(List.of("Main"), modules.stream().map(Module::getName).toList());
        assertEquals(Set.of("Module 'NoPath' without 'rules-root' path in 'rules.xml' is skipped."),
                modules.getFirst().getProperties().get(OpenLCompileManager.ADDITIONAL_WARN_MESSAGES_KEY));
    }

    /** A custom file name processor failing on a module is named in the error of the module, with its failure. */
    @Test
    void namesTheCustomProcessorThatFailsOnAModule(@TempDir Path projectFolder) throws Exception {
        Files.write(projectFolder.resolve("Main.xlsx"), new byte[0]);
        Files.writeString(projectFolder.resolve("rules.xml"), """
                <project>
                    <name>failing</name>
                    <modules>
                        <module>
                            <name>Main</name>
                            <rules-root path="Main.xlsx"/>
                        </module>
                    </modules>
                    <properties-file-name-processor>%s</properties-file-name-processor>
                </project>
                """.formatted(FailingProcessor.class.getName()));

        var modules = new ProjectDescriptorBasedResolvingStrategy().resolveProject(projectFolder).getModules();

        assertEquals(Set.of("Custom file name processor '%s' failed to process 'Main.xlsx': %s"
                        .formatted(FailingProcessor.class.getName(), new IllegalStateException("no version"))),
                modules.getFirst().getProperties().get(OpenLCompileManager.ADDITIONAL_ERROR_MESSAGES_KEY));
    }

    /** A custom file name processor that fails on every file name. */
    public static final class FailingProcessor implements PropertiesFileNameProcessor {
        @Override
        public ITableProperties process(String modulePath) {
            throw new IllegalStateException("no version");
        }
    }
}
