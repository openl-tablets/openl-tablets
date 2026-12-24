package org.openl.rules.project.model;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProjectDescriptorTest {

    private static final Path DESCRIPTOR_ZIP = Path.of("test-resources/descriptor.zip");

    /** A descriptor another program is still writing: it ends before the elements it opened are closed. */
    private static final String UNFINISHED = """
            <?xml version="1.0" encoding="UTF-8"?>
            <project>
                <name>proj-d</name>
            """;

    /** A descriptor with a document type that declares its name in an entity. */
    private static final String WITH_ENTITY =
            "<!DOCTYPE project [<!ENTITY n 'Claims'>]><project><name>&n;</name></project>";

    /** A Markdown file of a table: its text starts with a front matter that has the table key. */
    private static final byte[] TABLE = "---\ntable: Datatype Rate\n---\n".getBytes(StandardCharsets.UTF_8);

    @Test
    void resolvesWildcardModulesInStablePathOrder(@TempDir Path projectFolder) throws Exception {
        Files.write(projectFolder.resolve("Zeta.xlsx"), new byte[0]);
        Files.write(projectFolder.resolve("Alpha.xlsx"), new byte[0]);
        var descriptor = new ProjectDescriptor();
        descriptor.setProjectFolder(projectFolder);
        var wildcardModule = new Module();
        wildcardModule.setRulesRootPath("*.xlsx");

        var modules = descriptor.getAllModulesMatchingPathPattern(wildcardModule, "*.xlsx");

        assertEquals(List.of("Alpha.xlsx", "Zeta.xlsx"),
                modules.stream().map(Module::getRulesRootPath).toList());
    }

    /** The owner file Excel writes beside a workbook it holds open is no workbook, and no module. */
    @Test
    void leavesOutTheOwnerFileExcelWritesBesideAnOpenWorkbook(@TempDir Path projectFolder) throws Exception {
        Files.write(projectFolder.resolve("Rates.xlsx"), new byte[0]);
        Files.write(projectFolder.resolve("~$Rates.xlsx"), new byte[165]);
        var descriptor = new ProjectDescriptor();
        descriptor.setProjectFolder(projectFolder);
        var wildcardModule = new Module();
        wildcardModule.setRulesRootPath("*.xlsx");

        var modules = descriptor.getAllModulesMatchingPathPattern(wildcardModule, "*.xlsx");

        assertEquals(List.of("Rates.xlsx"), modules.stream().map(Module::getRulesRootPath).toList());
    }

    @Test
    void wildcardMatchesAFolderOfMarkdownFilesAsAModuleOfItsOwn(@TempDir Path projectFolder) throws Exception {
        Files.createDirectories(projectFolder.resolve("rules/Auto-CA"));
        Files.createDirectories(projectFolder.resolve("rules/Auto-NY/Rates"));
        Files.createDirectories(projectFolder.resolve("rules/Auto-TX"));
        Files.write(projectFolder.resolve("rules/Auto-CA/rate.md"), TABLE);
        // The Markdown file of a folder can lie in a sub-folder of it
        Files.write(projectFolder.resolve("rules/Auto-NY/Rates/rate.md"), TABLE);
        // A folder of no Markdown file is no module
        Files.write(projectFolder.resolve("rules/Auto-TX/rate.xlsx"), new byte[0]);
        Files.write(projectFolder.resolve("rules/Auto-FL.xlsx"), new byte[0]);
        var descriptor = new ProjectDescriptor();
        descriptor.setProjectFolder(projectFolder);
        var wildcardModule = new Module();
        wildcardModule.setRulesRootPath("rules/Auto-*");

        var modules = descriptor.getAllModulesMatchingPathPattern(wildcardModule, "rules/Auto-*");

        assertEquals(List.of("rules/Auto-CA", "rules/Auto-FL.xlsx", "rules/Auto-NY"),
                modules.stream().map(Module::getRulesRootPath).toList());
        assertEquals(List.of("Auto-CA", "Auto-FL", "Auto-NY"), modules.stream().map(Module::getName).toList());
        // The files of a module folder belong to it: none is a module of its own
        assertEquals(List.of("rules/Auto-CA", "rules/Auto-NY"),
                descriptor.getAllModulesMatchingPathPattern(wildcardModule, "rules/**")
                        .stream()
                        .map(Module::getRulesRootPath)
                        .filter(path -> !path.endsWith(".xlsx"))
                        .toList());
    }

    /**
     * A folder of documentation is no module, and a workbook in a module folder stays a module of its own: a pattern
     * that matches folders too loses no workbook it matched before.
     */
    @Test
    void wildcardMakesAModuleOfAFolderOfTablesAlone(@TempDir Path projectFolder) throws Exception {
        Files.createDirectories(projectFolder.resolve("rules/Docs"));
        Files.createDirectories(projectFolder.resolve("rules/Rating/Factors"));
        Files.write(projectFolder.resolve("rules/Docs/Rates.xlsx"), new byte[0]);
        Files.write(projectFolder.resolve("rules/Docs/README.md"), "# Rates".getBytes(StandardCharsets.UTF_8));
        // A page of a site has a front matter of its own
        Files.write(projectFolder.resolve("rules/Docs/index.md"),
                "---\ntitle: Rates\n---\n".getBytes(StandardCharsets.UTF_8));
        // A byte order mark before the front matter
        Files.write(projectFolder.resolve("rules/Rating/Factors/age.md"),
                ("\uFEFF" + new String(TABLE, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8));
        Files.write(projectFolder.resolve("rules/Rating/Common.xlsx"), new byte[0]);
        var descriptor = new ProjectDescriptor();
        descriptor.setProjectFolder(projectFolder);
        var wildcardModule = new Module();
        wildcardModule.setRulesRootPath("rules/**");

        var modules = descriptor.getAllModulesMatchingPathPattern(wildcardModule, "rules/**");

        // The pages are matched as files, as before; their folder is no module
        assertEquals(List.of("rules/Docs/README.md", "rules/Docs/Rates.xlsx", "rules/Docs/index.md", "rules/Rating",
                        "rules/Rating/Common.xlsx"),
                modules.stream().map(Module::getRulesRootPath).toList());
    }

    /** A workbook a module declares is not matched again by a wildcard, however its path is written. */
    @Test
    void wildcardSkipsAWorkbookDeclaredWithADotFolder(@TempDir Path projectFolder) throws Exception {
        Files.createDirectories(projectFolder.resolve("rules"));
        Files.write(projectFolder.resolve("rules/Main.xlsx"), new byte[0]);
        Files.write(projectFolder.resolve("rules/Rates.xlsx"), new byte[0]);
        var declared = new Module();
        declared.setRulesRootPath("./rules/Main.xlsx");
        var wildcard = new Module();
        wildcard.setRulesRootPath("rules/*.xlsx");
        var descriptor = new ProjectDescriptor();
        descriptor.setProjectFolder(projectFolder);
        descriptor.setModules(new ArrayList<>(List.of(declared, wildcard)));

        var modules = descriptor.expand().getModules();

        assertEquals(List.of("rules/Main.xlsx", "rules/Rates.xlsx"),
                modules.stream().map(Module::getRulesRootPath).toList());
        assertEquals(List.of("Main", "Rates"), modules.stream().map(Module::getName).toList());
    }

    @Test
    void wildcardDeclaredWithADotFolderFindsItsWorkbooks(@TempDir Path projectFolder) throws Exception {
        Files.createDirectories(projectFolder.resolve("rules"));
        Files.write(projectFolder.resolve("rules/Main.xlsx"), new byte[0]);
        Files.write(projectFolder.resolve("rules/Rates.xlsx"), new byte[0]);
        Files.writeString(projectFolder.resolve(ProjectDescriptor.FILE_NAME), """
                <project>
                    <modules>
                        <module>
                            <name>Algorithm</name>
                            <rules-root path=".\\rules\\Main.xlsx"/>
                        </module>
                        <module>
                            <rules-root path="./rules/*.xlsx"/>
                        </module>
                    </modules>
                </project>
                """);

        var descriptor = ProjectDescriptor.load(projectFolder);

        assertEquals(List.of("rules/Main.xlsx", "rules/*.xlsx"),
                descriptor.getModules().stream().map(Module::getRulesRootPath).toList());
        var modules = descriptor.expand().getModules();
        assertEquals(List.of("rules/Main.xlsx", "rules/Rates.xlsx"),
                modules.stream().map(Module::getRulesRootPath).toList());
        assertEquals(List.of("Algorithm", "Rates"), modules.stream().map(Module::getName).toList());
    }

    @Test
    void aPathOfTheProjectFolderAloneIsKept() {
        var module = new Module();

        module.setRulesRootPath("./");
        assertEquals("./", module.getRulesRootPath());
        module.setRulesRootPath("././Main.xlsx");
        assertEquals("Main.xlsx", module.getRulesRootPath());
        module.setRulesRootPath(".//rules/Main.xlsx");
        assertEquals("rules/Main.xlsx", module.getRulesRootPath());
        module.setRulesRootPath(".//");
        assertEquals("./", module.getRulesRootPath());
        module.setRulesRootPath(null);
        assertNull(module.getRulesRootPath());
    }

    @Test
    void readsAPathDeclaredWithBackslashesAsSlashes() {
        var declared = """
                <project>
                    <modules>
                        <module>
                            <rules-root path="rules\\Algorithms.xlsx"/>
                        </module>
                    </modules>
                </project>
                """;

        var descriptor = ProjectDescriptor.read(new ByteArrayInputStream(declared.getBytes(StandardCharsets.UTF_8)));

        // Spelled the way Windows does: read as the one path every consumer compares and resolves.
        assertEquals("rules/Algorithms.xlsx", descriptor.getModules().getFirst().getRulesRootPath());
    }

    /**
     * A descriptor still being written is no descriptor: reading it gives nothing, and loading it tells the name of
     * the file, the line and the reason in the message (EPBDS-17364).
     */
    @Test
    void aDescriptorStillBeingWrittenIsNotRead(@TempDir Path projectFolder) throws IOException {
        var file = projectFolder.resolve(ProjectDescriptor.FILE_NAME);
        Files.writeString(file, UNFINISHED);

        assertNull(ProjectDescriptor.read(projectFolder));
        assertNull(ProjectDescriptor.read(new ByteArrayInputStream(UNFINISHED.getBytes(StandardCharsets.UTF_8)),
                "delta/proj-d/rules.xml"));
        var failure = assertThrows(IOException.class, () -> ProjectDescriptor.load(projectFolder));
        assertEquals("Failed to parse 'rules.xml': line 4, column 1: "
                + "XML document structures must start and end within the same entity.", failure.getMessage());
    }

    /** A missing descriptor is no descriptor, and loading it tells the file is missing (EPBDS-17364). */
    @Test
    void aMissingDescriptorIsNotRead(@TempDir Path projectFolder) {
        assertNull(ProjectDescriptor.read(projectFolder));
        assertNull(ProjectDescriptor.read(projectFolder.resolve(ProjectDescriptor.FILE_NAME)));
        var failure = assertThrows(NoSuchFileException.class, () -> ProjectDescriptor.load(projectFolder));
        assertEquals(projectFolder.resolve(ProjectDescriptor.FILE_NAME).toString(), failure.getFile());
    }

    @Test
    void loadsTheDescriptorOfAFolder(@TempDir Path projectFolder) throws IOException {
        Files.writeString(projectFolder.resolve(ProjectDescriptor.FILE_NAME), "<project><name>Loaded</name></project>");

        var descriptor = ProjectDescriptor.load(projectFolder);

        assertEquals("Loaded", descriptor.getName());
        assertEquals(projectFolder, descriptor.getProjectFolder());
    }

    /**
     * The name is read as the descriptor reads it: trimmed, its spaces collapsed. A descriptor without a name gives an
     * empty one; one with a DOCTYPE, which the descriptor refuses as well, and one that is not well-formed XML give
     * none and print nothing to the console.
     */
    @Test
    void readsTheNameAlone() {
        var console = System.err;
        var printed = new ByteArrayOutputStream();
        try (var err = new PrintStream(printed, true, StandardCharsets.UTF_8)) {
            System.setErr(err);
            assertEquals("Claim Auto", readName("<project><name>  Claim\n\t Auto </name><modules/></project>"));
            assertEquals("", readName("<project><modules/></project>"));
            assertNull(readName("<!DOCTYPE project><project><name>Claims</name></project>"));
            assertNull(readName(WITH_ENTITY));
            assertNull(readName(UNFINISHED));
        } finally {
            System.setErr(console);
        }
        assertEquals("", printed.toString(StandardCharsets.UTF_8));
        assertNull(ProjectDescriptor.read(new ByteArrayInputStream(WITH_ENTITY.getBytes(StandardCharsets.UTF_8))),
                "as the whole descriptor refuses it");
    }

    /** A dependency names a project the way the project names itself: spaces collapsed, a blank name none. */
    @Test
    void readsTheNameOfADependencyAsTheNameOfAProject() {
        var descriptor = ProjectDescriptor.read(new ByteArrayInputStream("""
                <project>
                    <name>Claims</name>
                    <dependencies>
                        <dependency>
                            <name>
                                Shared  Data
                            </name>
                        </dependency>
                        <dependency>
                            <name> </name>
                            <mavenArtifact> org.example:rates:1.0 </mavenArtifact>
                        </dependency>
                    </dependencies>
                </project>
                """.getBytes(StandardCharsets.UTF_8)));

        var dependencies = descriptor.getDependencies();
        assertEquals("Shared Data", dependencies.getFirst().getName());
        assertNull(dependencies.get(1).getName());
        assertEquals("org.example:rates:1.0", dependencies.get(1).getMavenArtifact());
    }

    private static @Nullable String readName(String descriptor) {
        return ProjectDescriptor.readName(new ByteArrayInputStream(descriptor.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void equalsAndHashCodeAreNullNameSafe() {
        // 'name' is nullable until expand() fills it - equals()/hashCode() must not throw on a null name
        var nullName1 = new ProjectDescriptor();
        var nullName2 = new ProjectDescriptor();
        var named = new ProjectDescriptor();
        named.setName("project");

        assertEquals(nullName1, nullName1);
        assertEquals(nullName1, nullName2);
        assertEquals(nullName1.hashCode(), nullName2.hashCode());

        assertNotEquals(nullName1, named);
        assertNotEquals(named, nullName1);
        assertNotEquals(nullName1, new Object());

        // a null-name descriptor must survive hash-based collections (relies on both equals() and hashCode())
        var descriptors = new HashSet<ProjectDescriptor>();
        descriptors.add(nullName1);
        assertTrue(descriptors.contains(nullName2));
        assertFalse(descriptors.contains(named));
    }

    @Test
    void testReadDescriptor1() throws Exception {
        var descriptor = ProjectDescriptor.read(Path.of("test-resources/descriptor/rules1.xml")).expand();
        assertReadDescriptor1(descriptor);
        final var rootFolder = Path.of("test-resources/descriptor").toAbsolutePath();
        var module1 = descriptor.getModules().getFirst();
        assertTrue(module1.getRulesPath().startsWith(rootFolder));
        var module2 = descriptor.getModules().get(1);
        assertTrue(module2.getRulesPath().startsWith(rootFolder));
    }

    @Test
    void zipArchive_testReadDescriptor1() throws Exception {
        try (FileSystem fs = openZipFile(DESCRIPTOR_ZIP)) {
            final var rootFolder = fs.getPath("/");
            var descriptor = ProjectDescriptor.read(fs.getPath("/rules1.xml")).expand();
            assertReadDescriptor1(descriptor);
            var module1 = descriptor.getModules().getFirst();
            assertTrue(module1.getRulesPath().startsWith(rootFolder));
            var module2 = descriptor.getModules().get(1);
            assertTrue(module2.getRulesPath().startsWith(rootFolder));
        }
    }

    private void assertReadDescriptor1(ProjectDescriptor descriptor) {
        assertEquals("Project name", descriptor.getName());
        assertEquals("comment", descriptor.getComment());
        assertEquals(2, descriptor.getModules().size());
        assertArrayEquals(new String[]{"%lob%"}, descriptor.getPropertiesFileNamePatterns());
        assertEquals("default.DefaultPropertiesFileNameProcessor", descriptor.getPropertiesFileNameProcessor());
        var module1 = descriptor.getModules().getFirst();
        assertEquals("MyModule1", module1.getName());
        assertEquals("MyModule1.xls",
                module1.getRulesPath().getName(module1.getRulesPath().getNameCount() - 1).toString());
        assertEquals("MyModule1.xls", module1.getRulesRootPath());
        assertTrue(module1.getRulesPath().isAbsolute());

        var module2 = descriptor.getModules().get(1);
        assertEquals("MyModule2", module2.getName());
        assertEquals("MyModule2.xls",
                module2.getRulesPath().getName(module2.getRulesPath().getNameCount() - 1).toString());
        assertEquals("MyModule2.xls", module2.getRulesRootPath());
        assertTrue(module2.getRulesPath().isAbsolute());

        assertEquals(2, descriptor.getClasspath().size());

        var classpathEntry1 = descriptor.getClasspath().getFirst();
        assertEquals("path1", classpathEntry1);

        var classpathEntry2 = descriptor.getClasspath().get(1);
        assertEquals("path2", classpathEntry2);

        assertNotNull(descriptor.getModules());
        assertEquals(2, descriptor.getModules().size());
        var module = descriptor.getModules().getFirst();
        if (!"MyModule2".equals(module.getName())) {
            module = descriptor.getModules().get(1);
        }
        assertNotNull(module.getMethodFilter());
        assertNotNull(module.getMethodFilter().getIncludes());
        assertEquals(1, module.getMethodFilter().getIncludes().size());
        assertNotNull(module.getMethodFilter().getExcludes());
        Iterator<String> itr = module.getMethodFilter().getIncludes().iterator();
        var value = itr.next();
        assertEquals("*", value);

        assertNotNull(descriptor.getDependencies());
        assertEquals(1, descriptor.getDependencies().size());
        var projectDependencyDescriptor = descriptor.getDependencies().getFirst();
        assertEquals("someProjectName", projectDependencyDescriptor.getName());
        assertFalse(projectDependencyDescriptor.isAutoIncluded());
    }

    @Test
    void testReadDescriptor2() throws Exception {
        var pd = ProjectDescriptor.read(Path.of("test-resources/descriptor/rules2.xml")).expand();
        assertEquals(2, pd.getModules().size());
    }

    @Test
    void zipArchive_testReadDescriptor2() throws Exception {
        try (FileSystem fs = openZipFile(DESCRIPTOR_ZIP)) {
            var pd = ProjectDescriptor.read(fs.getPath("/rules2.xml")).expand();
            assertEquals(2, pd.getModules().size());
        }
    }

    @Test
    void testReadDescriptor3_emptyModules() {
        var descriptor = ProjectDescriptor.read(Path.of("test-resources/descriptor/rules3.xml"));
        assertTrue(descriptor.getModules().isEmpty());
    }

    @Test
    void zipArchive_testReadDescriptor3_emptyModules() throws Exception {
        try (FileSystem fs = openZipFile(DESCRIPTOR_ZIP)) {
            var descriptor = ProjectDescriptor.read(fs.getPath("/rules3.xml")).expand();
            assertTrue(descriptor.getModules().isEmpty());
        }
    }

    @Test
    void testWriteDescriptor1() {
        var descriptor = new ProjectDescriptor();
        descriptor.setName("name1");
        descriptor.setComment("comment1");
        descriptor.setPropertiesFileNamePatterns(new String[]{"{lob}"});
        descriptor.setPropertiesFileNameProcessor("default.DefaultPropertiesFileNameProcessor");

        var dependencies = new ArrayList<ProjectDependencyDescriptor>();
        var dependencyDescriptor = new ProjectDependencyDescriptor();
        dependencyDescriptor.setName("someProjectName");
        dependencyDescriptor.setAutoIncluded(false);
        dependencies.add(dependencyDescriptor);
        descriptor.setDependencies(dependencies);
        descriptor.setExposedMethods(new ExposedMethods());
        descriptor.getExposedMethods().setIncludes(Set.of(" INCL "));
        descriptor.getExposedMethods().setExcludes(Set.of(" excl "));

        var module1 = new Module();
        module1.setName("name1");
        module1.setRulesRootPath("path1");
        module1.setMethodFilter(new MethodFilter());

        var classpath = new ArrayList<String>();
        classpath.add("path1");
        classpath.add("path2");
        descriptor.setClasspath(classpath);

        var modules = new ArrayList<Module>();
        modules.add(module1);
        descriptor.setModules(modules);

        module1.getMethodFilter().addIncludePattern(" * ");
        module1.getMethodFilter().addExcludePattern(" * ");
        module1.getMethodFilter().addExcludePattern("  ");

        var dest = new String(descriptor.toBytes(), StandardCharsets.UTF_8);

        var expected = """
                <project>
                    <name>name1</name>
                    <comment>comment1</comment>
                    <modules>
                        <module>
                            <name>name1</name>
                            <rules-root path="path1"/>
                            <method-filter>
                                <includes>
                                    <value>*</value>
                                </includes>
                                <excludes>
                                    <value>*</value>
                                </excludes>
                            </method-filter>
                        </module>
                    </modules>
                    <classpath>
                        <entry path="path1"/>
                        <entry path="path2"/>
                    </classpath>
                    <dependencies>
                        <dependency>
                            <name>someProjectName</name>
                        </dependency>
                    </dependencies>
                    <properties-file-name-pattern>{lob}</properties-file-name-pattern>
                    <properties-file-name-processor>default.DefaultPropertiesFileNameProcessor</properties-file-name-processor>
                    <exposed-methods>
                        <include>INCL</include>
                        <exclude>excl</exclude>
                    </exposed-methods>
                </project>
                """;
        assertEquals(expected, dest);
    }

    @Test
    void testModulePathPatterns() throws Exception {
        // test ?
        assertEquals(4, ProjectDescriptor.read(Path.of("./test-resources/rules1.xml")).expand().getModules().size());
        // test *
        assertEquals(2, ProjectDescriptor.read(Path.of("./test-resources/rules2.xml")).expand().getModules().size());
        // test **
        assertEquals(2, ProjectDescriptor.read(Path.of("./test-resources/rules3.xml")).expand().getModules().size());
        // test complex
        assertEquals(2, ProjectDescriptor.read(Path.of("./test-resources/rules4.xml")).expand().getModules().size());
    }

    @Test
    void zipArchive_testModulePathPatterns() throws Exception {
        try (FileSystem fs = openZipFile(Path.of("test-resources/test-resources.zip"))) {
            // test ?
            assertEquals(6, ProjectDescriptor.read(fs.getPath("/rules1.xml")).expand().getModules().size());
            // test *
            assertEquals(2, ProjectDescriptor.read(fs.getPath("/rules2.xml")).expand().getModules().size());
            // test **
            assertEquals(2, ProjectDescriptor.read(fs.getPath("/rules3.xml")).expand().getModules().size());
            // test complex
            assertEquals(2, ProjectDescriptor.read(fs.getPath("/rules4.xml")).expand().getModules().size());
        }
    }

    @Test
    void testClassPathUrls() {
        var projectDescriptor = ProjectDescriptor.read(Path.of("./test-resources/descriptor/rules-clspth.xml"));
        assertEquals(10, projectDescriptor.getClassPathUrls().length);
    }

    /** A classpath entry named with a space or a percent sign is read, relative to the project or absolute. */
    @Test
    void classPathReadsEntriesNamedWithSpaces(@TempDir Path tempDir) throws Exception {
        var project = Files.createDirectories(tempDir.resolve("project"));
        Files.writeString(Files.createDirectories(project.resolve("my classes")).resolve("relative.txt"), "x");
        Files.writeString(Files.createDirectories(project.resolve("a%20b")).resolve("percent.txt"), "x");
        var outside = Files.createDirectories(tempDir.resolve("shared classes"));
        Files.writeString(outside.resolve("absolute.txt"), "x");
        var projectDescriptor = new ProjectDescriptor();
        projectDescriptor.setProjectFolder(project);
        projectDescriptor.setClasspath(List.of("my classes/", "a%20b/", outside.toString()));

        try (var classLoader = new URLClassLoader(projectDescriptor.getClassPathUrls(), null)) {
            assertNotNull(classLoader.getResource("relative.txt"));
            assertNotNull(classLoader.getResource("percent.txt"));
            assertNotNull(classLoader.getResource("absolute.txt"));
        }
    }

    /** The classpath keeps the order of rules.xml; the files a pattern matches follow in the order of their paths. */
    @Test
    void classPathKeepsTheDeclaredOrder(@TempDir Path project) throws Exception {
        var declared = List.of("f/", "b/", "e/", "a/", "d/", "c/", "lib/**/*.jar");
        for (var folder : List.of("a", "b", "c", "d", "e", "f", "lib/z", "lib/y", "lib/x")) {
            Files.createDirectories(project.resolve(folder));
        }
        for (var jar : List.of("lib/x/3.jar", "lib/z/1.jar", "lib/y/2.jar")) {
            Files.writeString(project.resolve(jar), "");
        }
        var projectDescriptor = new ProjectDescriptor();
        projectDescriptor.setProjectFolder(project);
        projectDescriptor.setClasspath(declared);

        var projectUri = project.toUri();
        var entries = Arrays.stream(projectDescriptor.getClassPathUrls())
                .skip(1)
                .map(url -> projectUri.relativize(URI.create(url.toString())).toString())
                .toList();

        assertEquals(List.of("f/", "b/", "e/", "a/", "d/", "c/", "lib/x/3.jar", "lib/y/2.jar", "lib/z/1.jar"),
                entries);
    }

    @Test
    void zipArchive_testClassPathUrls() throws Exception {
        try (FileSystem fs = openZipFile(DESCRIPTOR_ZIP)) {
            var projectDescriptor = ProjectDescriptor.read(fs.getPath("/rules-clspth.xml")).expand();
            assertEquals(10, projectDescriptor.getClassPathUrls().length);
            assertArrayEquals(projectDescriptor.getClassPathUrls(), projectDescriptor.getClassPathUrls());
        }
    }

    @Test
    void zipArchive_testClassPathUrls_internalDescriptor() throws Exception {
        try (FileSystem fs = openZipFile(DESCRIPTOR_ZIP)) {
            var projectDescriptor = ProjectDescriptor.read(fs.getPath("/internal/rules-clspth.xml")).expand();
            assertEquals(10, projectDescriptor.getClassPathUrls().length);
            assertArrayEquals(projectDescriptor.getClassPathUrls(), projectDescriptor.getClassPathUrls());
        }
    }

    @Test
    void zipArchive_classPathReadsArchiveInFolderNamedWithPercentEscape(@TempDir Path tempDir) throws Exception {
        var zip = Files.createDirectories(tempDir.resolve("a%41b")).resolve("project.zip");
        try (FileSystem fs = FileSystems.newFileSystem(zip, Map.of("create", "true"))) {
            Files.writeString(Files.createDirectories(fs.getPath("/project")).resolve("resource.txt"), "content");
        }
        try (FileSystem fs = openZipFile(zip)) {
            var projectDescriptor = new ProjectDescriptor();
            projectDescriptor.setProjectFolder(fs.getPath("/project"));
            try (var classLoader = new URLClassLoader(projectDescriptor.getClassPathUrls(), null)) {
                assertNotNull(classLoader.getResource("resource.txt"));
            }
        }
    }

    @Test
    void zipArchive_releaseClassPathDeletesExtractedTempJars() throws Exception {
        try (FileSystem fs = openZipFile(DESCRIPTOR_ZIP)) {
            var projectDescriptor = ProjectDescriptor.read(fs.getPath("/rules-clspth.xml")).expand();

            // Nested jars inside the project archive are extracted to temp files in java.io.tmpdir.
            var tempJars = new ArrayList<Path>();
            for (URL url : projectDescriptor.getClassPathUrls()) {
                Path path = toFilePath(url);
                if (path != null && path.getFileName().toString().startsWith("tmp-")) {
                    tempJars.add(path);
                }
            }
            assertFalse(tempJars.isEmpty(), "expected nested jars to be extracted to temp files");
            for (Path tempJar : tempJars) {
                assertTrue(Files.exists(tempJar), "temp jar must exist before release: " + tempJar);
            }

            projectDescriptor.releaseClassPath();

            for (Path tempJar : tempJars) {
                assertFalse(Files.exists(tempJar), "temp jar must be deleted after release: " + tempJar);
            }
        }
    }

    @Test
    void zipArchive_extractedTempJarsAreDeletedWhenDescriptorIsCollected() throws Exception {
        try (FileSystem fs = openZipFile(DESCRIPTOR_ZIP)) {
            var tempJars = extractClasspathTempJars(fs);
            assertFalse(tempJars.isEmpty(), "expected nested jars to be extracted to temp files");
            tempJars.forEach(p -> assertTrue(Files.exists(p), "temp jar must exist before GC: " + p));

            // No explicit releaseClassPath(): the descriptor is dropped, like callers that never release it
            // (PropertiesFileNameProcessorBuilder / ProjectResourceLoader). The Cleaner must delete the temp jars
            // once the descriptor is garbage-collected.
            awaitDeleted(tempJars);
        }
    }

    @Test
    void testReadPropertiesFileNamePattern() {
        ProjectDescriptor pd = ProjectDescriptor.read(Path.of("test-resources/xml/rules1.xml"));

        assertArrayEquals(new String[]{"properties-file-name-pattern"}, pd.getPropertiesFileNamePatterns());
        assertEquals("properties-file-name-processor", pd.getPropertiesFileNameProcessor());
    }

    @Test
    void testReadMultiPropertiesFileNamePatterns() {
        ProjectDescriptor pd = ProjectDescriptor.read(Path.of("test-resources/multi-file-name-pattern/rules.xml"));

        assertEquals("test ?", pd.getName());
        List<Module> modules = pd.getModules();
        assertNotNull(modules);
        assertEquals(1, modules.size());
        var m = modules.getFirst();
        assertEquals("testmodule", m.getName());
        assertEquals("dependencies/test3/module/dependency-module?/dependency?.xls", m.getRulesRootPath());
        assertArrayEquals(new String[]{"%lob%-%usState%", "Tests-*", "DataTables"}, pd.getPropertiesFileNamePatterns());
    }

    @Test
    void testReadExposedMethods() {
        ProjectDescriptor pd = ProjectDescriptor.read(Path.of("test-resources/xml/rules-with-exposed-methods.xml"));

        assertNotNull(pd.getExposedMethods());
        assertNotNull(pd.getExposedMethods().getIncludes());
        assertEquals(2, pd.getExposedMethods().getIncludes().size());
        assertTrue(pd.getExposedMethods().getIncludes().contains("get*"));
        assertTrue(pd.getExposedMethods().getIncludes().contains("calculatePremium"));
        assertNotNull(pd.getExposedMethods().getExcludes());
        assertEquals(1, pd.getExposedMethods().getExcludes().size());
        assertTrue(pd.getExposedMethods().getExcludes().contains("internal*"));
    }

    @Test
    void testReadWithoutExposedMethods() {
        ProjectDescriptor pd = ProjectDescriptor.read(Path.of("test-resources/xml/rules1.xml"));

        assertNull(pd.getExposedMethods());
    }

    @Test
    void testExposedMethodsRoundTrip() {
        var pd = ProjectDescriptor.read(Path.of("test-resources/xml/rules-with-exposed-methods.xml"));

        var pd2 = ProjectDescriptor.read(new ByteArrayInputStream(pd.toBytes()));

        assertNotNull(pd2.getExposedMethods());
        assertEquals(pd.getExposedMethods().getIncludes().size(), pd2.getExposedMethods().getIncludes().size());
        assertTrue(pd2.getExposedMethods().getIncludes().contains("get*"));
        assertTrue(pd2.getExposedMethods().getIncludes().contains("calculatePremium"));
        assertEquals(pd.getExposedMethods().getExcludes().size(), pd2.getExposedMethods().getExcludes().size());
        assertTrue(pd2.getExposedMethods().getExcludes().contains("internal*"));
    }

    @Test
    void testMultiPropertiesFileNamePatternsRoundTrip() {
        var pd = ProjectDescriptor.read(Path.of("test-resources/multi-file-name-pattern/rules.xml"));

        var pd1 = ProjectDescriptor.read(new ByteArrayInputStream(pd.toBytes()));

        assertEquals("test ?", pd1.getName());
        List<Module> modules = pd1.getModules();
        assertNotNull(modules);
        assertEquals(1, modules.size());
        var m = modules.getFirst();
        assertEquals("testmodule", m.getName());
        assertEquals("dependencies/test3/module/dependency-module?/dependency?.xls", m.getRulesRootPath());
        assertArrayEquals(new String[]{"%lob%-%usState%", "Tests-*", "DataTables"}, pd1.getPropertiesFileNamePatterns());
    }

    @Test
    void testWriteOmitsBlankProjectFields() {
        var descriptor = new ProjectDescriptor();
        descriptor.setName("   ");
        descriptor.setComment("");
        descriptor.setPropertiesFileNameProcessor("\t");
        descriptor.setPropertiesFileNamePatterns(new String[]{null, "", "  "});
        descriptor.setClasspath(new ArrayList<>(List.of("", "  ")));
        descriptor.setDependencies(new ArrayList<>());
        descriptor.setOpenapi(new OpenAPI("  ", null, "", null));
        var em = new ExposedMethods();
        em.setIncludes(new HashSet<>(Arrays.asList("", null, " ")));
        em.setExcludes(new HashSet<>(Arrays.asList("", null, " ")));
        descriptor.setExposedMethods(em);

        var dest = new String(descriptor.toBytes(), StandardCharsets.UTF_8);

        assertEquals("<project/>\n", dest);
    }

    @Test
    void testWriteFiltersBlankPropertiesFileNamePatterns() {
        var descriptor = new ProjectDescriptor();
        descriptor.setName("p");
        descriptor.setPropertiesFileNamePatterns(new String[]{"", "{lob}-{state}", null, "  "});

        var dest = new String(descriptor.toBytes(), StandardCharsets.UTF_8);

        assertEquals("""
                <project>
                    <name>p</name>
                    <properties-file-name-pattern>{lob}-{state}</properties-file-name-pattern>
                </project>
                """, dest);
    }

    @Test
    void testWriteFiltersBlankClasspathEntries() {
        var descriptor = new ProjectDescriptor();
        descriptor.setName("p");
        descriptor.setClasspath(new ArrayList<>(List.of("lib/*.jar", "")));

        var dest = new String(descriptor.toBytes(), StandardCharsets.UTF_8);

        assertEquals("""
                <project>
                    <name>p</name>
                    <classpath>
                        <entry path="lib/*.jar"/>
                    </classpath>
                </project>
                """, dest);
    }

    /** The file and the modules of {@code <openapi>} are read without the spaces written around them. */
    @Test
    void readsOpenApiWithoutSpacesAround() {
        var openapi = ProjectDescriptor.read(new ByteArrayInputStream("""
                <project>
                    <name>p</name>
                    <openapi>
                        <path>
                            api/openapi.yaml
                        </path>
                        <model-module-name> Data  Model </model-module-name>
                        <algorithm-module-name>
                            Rules
                        </algorithm-module-name>
                        <mode>RECONCILIATION</mode>
                    </openapi>
                </project>
                """.getBytes(StandardCharsets.UTF_8))).getOpenapi();

        assertEquals("api/openapi.yaml", openapi.getPath());
        assertEquals("Data Model", openapi.getModelModuleName());
        assertEquals("Rules", openapi.getAlgorithmModuleName());
    }

    /** The class of the properties file name processor is read without the spaces written around it. */
    @Test
    void readsTheProcessorClassWithoutSpacesAround() {
        var descriptor = ProjectDescriptor.read(new ByteArrayInputStream("""
                <project>
                    <name>p</name>
                    <properties-file-name-processor>
                        com.example.LobProcessor
                    </properties-file-name-processor>
                </project>
                """.getBytes(StandardCharsets.UTF_8)));

        assertEquals("com.example.LobProcessor", descriptor.getPropertiesFileNameProcessor());
    }

    @Test
    void testWriteKeepsOpenApiWithPath() {
        var descriptor = new ProjectDescriptor();
        descriptor.setName("p");
        descriptor.setOpenapi(new OpenAPI("api.yaml", OpenAPI.Mode.RECONCILIATION, "", null));

        var dest = new String(descriptor.toBytes(), StandardCharsets.UTF_8);

        assertEquals("""
                <project>
                    <name>p</name>
                    <openapi>
                        <path>api.yaml</path>
                        <mode>RECONCILIATION</mode>
                    </openapi>
                </project>
                """, dest);
    }

    @Test
    void testWriteOmitsDefaultReconciliationOpenApi() {
        for (String defaultPath : List.of("openapi.yaml", "openapi.yml", "openapi.json")) {
            var descriptor = new ProjectDescriptor();
            descriptor.setName("p");
            descriptor.setOpenapi(new OpenAPI(defaultPath, OpenAPI.Mode.RECONCILIATION, null, null));

            var dest = new String(descriptor.toBytes(), StandardCharsets.UTF_8);

            assertEquals("""
                    <project>
                        <name>p</name>
                    </project>
                    """, dest, "for path " + defaultPath);
        }
    }

    @Test
    void testWriteKeepsGenerationOpenApiEvenForDefaultPath() {
        var descriptor = new ProjectDescriptor();
        descriptor.setName("p");
        descriptor.setOpenapi(new OpenAPI("openapi.yaml", OpenAPI.Mode.GENERATION, null, null));

        var dest = new String(descriptor.toBytes(), StandardCharsets.UTF_8);

        assertEquals("""
                <project>
                    <name>p</name>
                    <openapi>
                        <path>openapi.yaml</path>
                        <mode>GENERATION</mode>
                    </openapi>
                </project>
                """, dest);
    }

    @Test
    void testWriteKeepsReconciliationOpenApiWithModelOverrides() {
        var descriptor = new ProjectDescriptor();
        descriptor.setName("p");
        descriptor.setOpenapi(new OpenAPI("openapi2.yaml", OpenAPI.Mode.RECONCILIATION, "Model", null));

        var dest = new String(descriptor.toBytes(), StandardCharsets.UTF_8);

        assertEquals("""
                <project>
                    <name>p</name>
                    <openapi>
                        <path>openapi2.yaml</path>
                        <model-module-name>Model</model-module-name>
                        <mode>RECONCILIATION</mode>
                    </openapi>
                </project>
                """, dest);
    }

    @Test
    void testWriteDropsModulesWithoutRulesRootPath() {
        var noPath = new Module();
        noPath.setName("orphan");
        var blankPath = new Module();
        blankPath.setRulesRootPath("  ");
        var valid = new Module();
        valid.setName("kept");
        valid.setRulesRootPath("rules/A.xlsx");
        var descriptor = new ProjectDescriptor();
        descriptor.setName("p");
        descriptor.setModules(new ArrayList<>(List.of(noPath, blankPath, valid)));

        var dest = new String(descriptor.toBytes(), StandardCharsets.UTF_8);

        assertEquals("""
                <project>
                    <name>p</name>
                    <modules>
                        <module>
                            <name>kept</name>
                            <rules-root path="rules/A.xlsx"/>
                        </module>
                    </modules>
                </project>
                """, dest);
    }

    @Test
    void testReadSkipsBlankAndMissingClasspathEntries() {
        var xml = """
                <project>
                    <name>p</name>
                    <classpath>
                        <entry/>
                        <entry path=""/>
                        <entry path="   "/>
                        <entry path="lib/*.jar"/>
                        <entry path="  lib/extra.jar  "/>
                    </classpath>
                </project>
                """;
        var pd = ProjectDescriptor.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        assertNotNull(pd);
        assertEquals(2, pd.getClasspath().size());
        assertEquals("lib/*.jar", pd.getClasspath().getFirst());
        assertEquals("lib/extra.jar", pd.getClasspath().get(1));
    }

    @Test
    void testReadBlankClasspathEntriesDoesNotBreakClassPathUrlsResolution() {
        var xml = """
                <project>
                    <name>p</name>
                    <classpath>
                        <entry/>
                        <entry path="   "/>
                    </classpath>
                </project>
                """;
        var pd = ProjectDescriptor.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        pd.setProjectFolder(Path.of("."));
        // Should not throw NPE inside processClasspathPathPatterns
        assertNotNull(pd.getClassPathUrls());
    }

    @Test
    void testReadTrimsRulesRootPathAttribute() {
        var xml = """
                <project>
                    <name>p</name>
                    <modules>
                        <module>
                            <name>m1</name>
                            <rules-root path="  rules/A.xlsx  "/>
                        </module>
                        <module>
                            <name>m-blank</name>
                            <rules-root path="   "/>
                        </module>
                        <module>
                            <name>m-empty</name>
                            <rules-root path=""/>
                        </module>
                    </modules>
                </project>
                """;
        var pd = ProjectDescriptor.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        assertNotNull(pd);
        assertEquals(3, pd.getModules().size());
        assertEquals("rules/A.xlsx", pd.getModules().getFirst().getRulesRootPath());
        assertNull(pd.getModules().get(1).getRulesRootPath());
        assertNull(pd.getModules().get(2).getRulesRootPath());
    }

    @Test
    void testWriteOmitsEmptyMethodFilterOnValidModule() {
        var module = new Module();
        module.setName("  ");
        module.setRulesRootPath("rules/A.xlsx");
        var mf = new MethodFilter();
        mf.setIncludes(new HashSet<>());
        mf.setExcludes(new HashSet<>());
        module.setMethodFilter(mf);
        var descriptor = new ProjectDescriptor();
        descriptor.setName("p");
        descriptor.setModules(new ArrayList<>(List.of(module)));

        var dest = new String(descriptor.toBytes(), StandardCharsets.UTF_8);

        assertEquals("""
                <project>
                    <name>p</name>
                    <modules>
                        <module>
                            <rules-root path="rules/A.xlsx"/>
                        </module>
                    </modules>
                </project>
                """, dest);
    }

    /**
     * Default state of {@link ProjectDependencyDescriptor}: only {@code mavenArtifact} is set; {@code name}
     * and {@code autoIncluded} are left untouched. The marshalled output must be a bare jar entry — no
     * {@code <name>}, no {@code <autoIncluded>} — so the migrator's
     * {@code <dependency><mavenArtifact>...</></>} shape (asserted by the {@code openl-migrate-pomless}
     * IT regex) round-trips intact. Locks in the {@link Boolean} boxing of {@code autoIncluded}: with a
     * primitive {@code boolean} this would emit {@code <autoIncluded>false</>} despite never being set.
     */
    @Test
    void writeDependencyWithDefaultValuesOmitsAutoIncluded() {
        var descriptor = new ProjectDescriptor();
        descriptor.setName("consumer");
        var module = new Module();
        module.setRulesRootPath("rules/*.xlsx");
        descriptor.setModules(new ArrayList<>(List.of(module)));

        var dep = new ProjectDependencyDescriptor();
        // Bare jar entry: setAutoIncluded is intentionally NOT called — autoIncluded is a zip/OpenL
        // concept and has no meaning for a plain jar on the classpath.
        dep.setMavenArtifact("org.apache.commons:commons-text:jar:1.15.0");
        descriptor.setDependencies(new ArrayList<>(List.of(dep)));

        var dest = new String(descriptor.toBytes(), StandardCharsets.UTF_8);

        assertEquals("""
                <project>
                    <name>consumer</name>
                    <modules>
                        <module>
                            <rules-root path="rules/*.xlsx"/>
                        </module>
                    </modules>
                    <dependencies>
                        <dependency>
                            <mavenArtifact>org.apache.commons:commons-text:jar:1.15.0</mavenArtifact>
                        </dependency>
                    </dependencies>
                </project>
                """, dest);
    }

    /**
     * Explicit {@code setAutoIncluded(false)} marshals exactly like the default (no element at all):
     * the {@link ProjectDependencyDescriptor#beforeMarshal} cleanup collapses {@code false} → {@code null}
     * so that absent and explicit-false produce the same on-disk shape. The opt-in signal only ever
     * appears when it carries a non-default value ({@code true}); a redundant {@code false} would only
     * clutter migrated rules.xml files.
     */
    @Test
    void writeDependencyWithExplicitAutoIncludedFalseOmitsIt() {
        var descriptor = new ProjectDescriptor();
        descriptor.setName("consumer");
        var module = new Module();
        module.setRulesRootPath("rules/*.xlsx");
        descriptor.setModules(new ArrayList<>(List.of(module)));

        var dep = new ProjectDependencyDescriptor();
        dep.setName("Domain");
        dep.setAutoIncluded(false);
        descriptor.setDependencies(new ArrayList<>(List.of(dep)));

        var dest = new String(descriptor.toBytes(), StandardCharsets.UTF_8);

        assertEquals("""
                <project>
                    <name>consumer</name>
                    <modules>
                        <module>
                            <rules-root path="rules/*.xlsx"/>
                        </module>
                    </modules>
                    <dependencies>
                        <dependency>
                            <name>Domain</name>
                        </dependency>
                    </dependencies>
                </project>
                """, dest);
    }

    /**
     * Complement to {@link #writeDependencyWithDefaultValuesOmitsAutoIncluded}: an explicit
     * {@code setAutoIncluded(true)} must marshal as {@code <autoIncluded>true</autoIncluded>}. Pins
     * the round-trip for OpenL sibling entries that opt into workspace name-auto-inclusion.
     */
    @Test
    void writeDependencyWithAutoIncludedTrueEmitsIt() {
        var descriptor = new ProjectDescriptor();
        descriptor.setName("consumer");
        var module = new Module();
        module.setRulesRootPath("rules/*.xlsx");
        descriptor.setModules(new ArrayList<>(List.of(module)));

        var dep = new ProjectDependencyDescriptor();
        dep.setName("Domain");
        dep.setAutoIncluded(true);
        descriptor.setDependencies(new ArrayList<>(List.of(dep)));

        var dest = new String(descriptor.toBytes(), StandardCharsets.UTF_8);

        assertEquals("""
                <project>
                    <name>consumer</name>
                    <modules>
                        <module>
                            <rules-root path="rules/*.xlsx"/>
                        </module>
                    </modules>
                    <dependencies>
                        <dependency>
                            <name>Domain</name>
                            <autoIncluded>true</autoIncluded>
                        </dependency>
                    </dependencies>
                </project>
                """, dest);
    }

    private static FileSystem openZipFile(Path path) throws IOException {
        return FileSystems.newFileSystem(path, Thread.currentThread().getContextClassLoader());
    }

    private static Path toFilePath(URL url) {
        try {
            return "file".equals(url.getProtocol()) ? Path.of(url.toURI()) : null;
        } catch (URISyntaxException e) {
            return null;
        }
    }

    private static List<Path> extractClasspathTempJars(FileSystem fs) throws Exception {
        // Kept in a separate method so the descriptor reference does not survive on the caller's frame
        // and can be garbage-collected.
        var projectDescriptor = ProjectDescriptor.read(fs.getPath("/rules-clspth.xml")).expand();
        var tempJars = new ArrayList<Path>();
        for (URL url : projectDescriptor.getClassPathUrls()) {
            Path path = toFilePath(url);
            if (path != null && path.getFileName().toString().startsWith("tmp-")) {
                tempJars.add(path);
            }
        }
        return tempJars;
    }

    private static void awaitDeleted(List<Path> files) {
        // Generous timeout so the GC + Cleaner have time under CI load; the wait ends as soon as the jars are deleted.
        await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(50)).untilAsserted(() -> {
            System.gc();
            files.forEach(p -> assertFalse(Files.exists(p),
                    "temp jar must be deleted after the descriptor is garbage-collected: " + p));
        });
    }
}
