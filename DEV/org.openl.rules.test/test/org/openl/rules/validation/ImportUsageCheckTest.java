package org.openl.rules.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static org.openl.rules.validation.LintMessages.compile;
import static org.openl.rules.validation.LintMessages.location;
import static org.openl.rules.validation.LintMessages.summaries;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.CompiledOpenClass;
import org.openl.message.OpenLLintMessage;
import org.openl.message.OpenLMessage;

class ImportUsageCheckTest {

    /**
     * Common writes the imports, and Main depends on Common. Main finds LocalDate through the class import, DayOfWeek
     * through the package import and calls hypot of the static import of Math.
     */
    private static final String COMMON = """
            ---
            table: Environment
            ---

            | import | java.time                             |
            |--------|---------------------------------------|
            | import | java.time.*                           |
            | import | java.time.LocalDate                   |
            | import | java.util.List                        |
            | import | org.openl.rules.helpers.RulesUtils.*  |
            | import | java.util.concurrent                  |
            | import | com.example.missing                   |
            | import | java.lang.Math.*                      |
            | import | java.util.Collections.*               |
            | import | java.util.concurrent                  |
            """;

    private static final String MAIN_ENVIRONMENT = """
            ---
            table: Environment
            ---

            | dependency | Common    |
            |------------|-----------|
            | import     | java.time |
            """;

    private static final String MAIN_RULES = """
            ---
            table: Method String dayOf(LocalDate date)
            ---

            ```java
            DayOfWeek day = date.getDayOfWeek();
            return day.toString() + hypot(3.0, 4.0);
            ```
            """;

    private static final String BROKEN = """
            ---
            table: Method String broken()
            ---

            ```java
            return unknownName;
            ```
            """;

    /**
     * The messages that need no usage of the imports. A module writes the same text two times. An import names a
     * package that does not exist.
     */
    private static final List<String> WITHOUT_USAGE = List.of(
            "WARN Class or package 'com.example.missing' is not found.",
            "WARN Import 'java.util.concurrent' repeats import 'java.util.concurrent'.");

    @Test
    void findsTheImportsTheProjectCanDoWithout(@TempDir Path project) throws Exception {
        writeProject(project, MAIN_RULES);

        var found = check(project, false);

        // Only an import that no table uses can be one that a project depending on this one needs
        assertEquals(List.of(
                        "INFO No table of the project uses import 'java.util.Collections.*'.",
                        "INFO No table of the project uses import 'java.util.concurrent'.",
                        "WARN Class or package 'com.example.missing' is not found.",
                        "WARN Import 'java.time' also gives class 'LocalDate'.",
                        "WARN Import 'java.time' is also in module 'Common', which this module depends on.",
                        "WARN Import 'java.time.*' repeats import 'java.time'.",
                        "WARN Import 'java.util.List' is not needed: it is available by default.",
                        "WARN Import 'java.util.concurrent' repeats import 'java.util.concurrent'.",
                        "WARN Import 'org.openl.rules.helpers.RulesUtils.*' is not needed:"
                                + " it is available by default."),
                told(found));
        // Each is a message of the linter, by the module that writes the import
        assertTrue(found.stream().allMatch(OpenLLintMessage.class::isInstance));
        assertEquals(List.of("Import 'java.time' is also in module 'Common', which this module depends on."),
                summaries(found.stream()
                        .filter(message -> ((OpenLLintMessage) message).getModuleSource().contains("rules/Main"))
                        .toList()));
    }

    @Test
    void pointsAtTheCellOfTheImport(@TempDir Path project) throws Exception {
        writeProject(project, MAIN_RULES);

        var messages = check(project, false);

        // The rows of the table: its header, then an import a row
        var concurrent = location(messages, "No table of the project uses import 'java.util.concurrent'.");
        assertTrue(concurrent.getWbName().endsWith("Environment.md"), concurrent.getWbName());
        assertEquals("B7", concurrent.getCell());
        var time = location(messages, "Import 'java.time' is also in module 'Common', which this module depends on.");
        assertTrue(time.getWbPath().endsWith("Main"), time.getWbPath());
        assertEquals("B3", time.getCell());
    }

    /** What a table with an error uses is not known, so no import is told as not used. */
    @Test
    void tellsNoUnusedImportWhileATableHasAnError(@TempDir Path project) throws Exception {
        writeProject(project, BROKEN);

        var compiled = compile(project, null, false);
        assertTrue(compiled.hasErrors());

        assertEquals(WITHOUT_USAGE, told(found(compiled)));
    }

    /** The execution mode keeps no record of the imports. */
    @Test
    void tellsNothingAfterTheExecutionMode(@TempDir Path project) throws Exception {
        writeProject(project, MAIN_RULES);

        var compiled = compile(project, null, true);

        assertEquals(List.of(), found(compiled));
    }

    /**
     * Two imported packages have the class Element. The module looks for a short name in the imported packages in no
     * fixed order. Thus the class import is necessary in each order of the imports.
     */
    @ParameterizedTest
    @CsvSource({"javax.swing.text, org.w3c.dom", "org.w3c.dom, javax.swing.text"})
    void tellsNoClassImportThatAnotherPackageMakesNecessary(String first, String second, @TempDir Path project)
            throws Exception {
        writeModule(project, """
                | import | %s                  |
                |--------|---------------------|
                | import | %s                  |
                | import | org.w3c.dom.Element |
                """.formatted(first, second), "String nameOf(Element element)", """
                Node node = element;
                return node.getNodeName();
                """);

        var found = summaries(check(project, false));

        assertEquals(List.of("No table of the project uses import 'javax.swing.text'."), found);
    }

    /**
     * A class import of a class that does not exist reads as a package import. Neither the class nor the package
     * exists, and the order of the packages does not matter for a package that gives nothing.
     */
    @Test
    void warnsAboutAnImportOfNoClassAndNoPackage(@TempDir Path project) throws Exception {
        writeModule(project, """
                | import | org.w3c.dom                     |
                |--------|---------------------------------|
                | import | com.example.missing.Gone        |
                | import | com.example.missing.Gone.*      |
                """, "String nameOf(Element element)", "return element.toString();\n");

        assertEquals(List.of(
                        "WARN Class or package 'com.example.missing.Gone' is not found.",
                        "WARN Class or package 'com.example.missing.Gone' is not found."),
                told(check(project, false)));
    }

    /**
     * The module uses Element, which two imported packages give as different classes. The module finds the class of
     * the package the binder tries first, and the removal of any import can change that. Thus no import gets a message,
     * not even the unused static import and the import of no class and no package.
     */
    @Test
    void tellsNothingWhenTheModuleFindsAClassByTheOrderOfThePackages(@TempDir Path project) throws Exception {
        writeModule(project, """
                | import | javax.swing.text    |
                |--------|---------------------|
                | import | org.w3c.dom         |
                | import | java.lang.Math.*    |
                | import | com.example.missing |
                """, "String nameOf(Element element)", "return element.toString();\n");

        assertEquals(List.of(), summaries(check(project, false)));
    }

    /**
     * The module imports two classes Element. The module finds the class that the binder reads last, and the removal
     * of any import can change that. Thus no import gets a message, not even the unused static import.
     */
    @Test
    void tellsNothingWhenTheModuleFindsAClassByTheOrderOfTheClassImports(@TempDir Path project) throws Exception {
        writeModule(project, """
                | import | javax.swing.text.Element |
                |--------|--------------------------|
                | import | org.w3c.dom.Element      |
                | import | java.lang.Math.*         |
                """, "String nameOf(Element element)", "return element.toString();\n");

        assertEquals(List.of(), summaries(check(project, false)));
    }

    /**
     * The imported package bad has a Groovy class Element that does not compile. The class import gives Element, so
     * the module does not need the Groovy class. A look at the classes of the packages must not stop the compilation.
     */
    @Test
    void compilesWhenAnImportedPackageHasAGroovyClassThatDoesNotCompile(@TempDir Path project) throws Exception {
        writeModule(project, """
                | import | org.w3c.dom.Element |
                |--------|---------------------|
                | import | bad                 |
                """, "String nameOf(Element element)", "return element.toString();\n");
        var bad = Files.createDirectories(project.resolve("groovy/bad"));
        Files.writeString(bad.resolve("Element.groovy"), "package bad\nclass Element {\n");

        assertEquals(List.of("INFO No table of the project uses import 'bad'."), told(check(project, false)));
    }

    /**
     * The imported package broken has a Groovy class Element that does not compile. Without the class import, the
     * module finds Element only when it tries org.w3c.dom first. Thus the class import gets no message, although
     * org.w3c.dom gives Node and Element.
     */
    @Test
    void tellsNoClassImportWhenAnotherPackageHasAClassThatCannotBeLoaded(@TempDir Path project) throws Exception {
        writeModule(project, """
                | import | org.w3c.dom.Element |
                |--------|---------------------|
                | import | org.w3c.dom         |
                | import | broken              |
                """, "String nameOf(Element element, Node node)", "return element.toString() + node;\n");
        var broken = Files.createDirectories(project.resolve("groovy/broken"));
        Files.writeString(broken.resolve("Element.groovy"), "package broken\nclass Element {\n");

        assertEquals(List.of("INFO No table of the project uses import 'broken'."), told(check(project, false)));
    }

    /**
     * The import names a Groovy class that does not compile. The class exists, so the check tells nothing about the
     * import. The compilation tells the error of the class once, on the cell of the import.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void leavesAnImportOfAGroovyClassThatDoesNotCompileToTheCompilation(boolean executionMode, @TempDir Path project)
            throws Exception {
        writeModule(project, """
                | import | java.time |
                |--------|-----------|
                | import | acme.Calc |
                """, "String dayOf(LocalDate date)", "return date.toString();\n");
        var acme = Files.createDirectories(project.resolve("groovy/acme"));
        Files.writeString(acme.resolve("Calc.groovy"), "package acme\nclass Calc {\n");

        var compiled = compile(project, null, executionMode);

        assertEquals(List.of(), found(compiled));
        var errors = List.copyOf(compiled.getAllMessages());
        assertEquals(List.of("Calc.groovy: 2: Missing '}' @ line 2, column 13."), summaries(errors));
        assertEquals("B3", location(errors, "Calc.groovy").getCell());
    }

    /**
     * Module Main imports the package of a datatype of project Shared, which another module of its project depends on.
     * The bean of the datatype is generated, so no file of the class path holds the package.
     */
    @Test
    void findsThePackageOfTheDatatypesOfAnotherProject(@TempDir Path workspace) throws Exception {
        var shared = Files.createDirectories(workspace.resolve("Shared/rules/Types"));
        Files.writeString(workspace.resolve("Shared/rules.xml"), """
                <project>
                    <name>Shared</name>
                    <modules>
                        <module>
                            <name>Types</name>
                            <rules-root path="rules/Types"/>
                        </module>
                    </modules>
                </project>
                """);
        Files.writeString(shared.resolve("Policy.md"), """
                ---
                table: Datatype Policy
                properties:
                    datatypePackage: com.acme.model
                ---

                | String | state |
                |--------|-------|
                """);
        var main = Files.createDirectories(workspace.resolve("Main"));
        writeModule(main, """
                | import | com.acme.model   |
                |--------|------------------|
                | import | com.acme.missing |
                """, "String stateOf(Policy policy)", "return policy.state;\n");
        Files.writeString(main.resolve("rules.xml"), """
                <project>
                    <name>Main</name>
                    <modules>
                        <module>
                            <name>Base</name>
                            <rules-root path="rules/Base"/>
                        </module>
                        <module>
                            <name>Main</name>
                            <rules-root path="rules/Main"/>
                        </module>
                    </modules>
                    <dependencies>
                        <dependency>
                            <name>Shared</name>
                            <autoIncluded>false</autoIncluded>
                        </dependency>
                    </dependencies>
                </project>
                """);
        Files.writeString(Files.createDirectories(main.resolve("rules/Base")).resolve("Environment.md"), environment("""
                | dependency | Shared/Types |
                |------------|--------------|
                """));
        var compiled = compile(main, workspace, false);

        assertFalse(compiled.hasErrors(), () -> compiled.getAllMessages().toString());
        assertEquals(List.of("WARN Class or package 'com.acme.missing' is not found."),
                told(found(compiled)));
    }

    /** What the tables of a module that is not loaded use is not known. Its classes are not known either. */
    @Test
    void tellsNothingWhileAModuleCannotBeLoaded(@TempDir Path project) throws Exception {
        writeModule(project, """
                | import | java.time           |
                |--------|---------------------|
                | import | com.example.missing |
                """, "String nothing()", "return \"none\";\n");
        Files.writeString(project.resolve("rules/Main/Policy.md"), """
                ---
                table: Datatype Policy
                ---

                | String | state |
                |--------|-------|
                """);
        assertEquals(2, check(project, false).size());

        Files.writeString(project.resolve("rules/Rating.xlsx"), "This is not a workbook");
        writeDescriptor(project, "Main", "Rating.xlsx");
        var compiled = compile(project, null, false);

        assertTrue(compiled.hasErrors());
        assertEquals(List.of(), summaries(found(compiled)));
        assertEquals(List.of(),
                summaries(LintMessages.check(DatatypeUsageCheck.getInstance(), compiled, module -> true)));
    }

    /** The missing dependency is written in an Environment table, so the module itself compiles. */
    @Test
    void tellsNothingWhileADependencyIsNotFound(@TempDir Path project) throws Exception {
        writeModule(project, """
                | dependency | Nope      |
                |------------|-----------|
                | import     | java.time |
                """, "String nothing()", "return \"none\";\n");
        var compiled = compile(project, null, false);

        assertTrue(compiled.hasErrors());
        assertEquals(List.of(), summaries(found(compiled)));
    }

    /** A package does not give a class declared inside another class, so the import of that class is necessary. */
    @Test
    void tellsNoImportOfANestedClassAsCovered(@TempDir Path project) throws Exception {
        writeModule(project, """
                | import | java.util.concurrent                                   |
                |--------|--------------------------------------------------------|
                | import | java.util.concurrent.ConcurrentHashMap$KeySetView      |
                """, "String sizeOf(TimeUnit unit, KeySetView view)", "return unit.toString() + view.size();\n");

        assertEquals(List.of(), summaries(check(project, false)));
    }

    /** OpenL gives java.util.Date by default, but java.sql has a Date too: the class import tells which one. */
    @Test
    void tellsNoDefaultClassImportThatAPackageMakesNecessary(@TempDir Path project) throws Exception {
        writeModule(project, """
                | import | java.sql       |
                |--------|----------------|
                | import | java.util.Date |
                """, "String stampOf(Date date)", """
                Timestamp stamp = new Timestamp(date.getTime());
                return date.toString() + stamp;
                """);

        assertEquals(List.of(), summaries(check(project, false)));
    }

    /**
     * Main gets org.w3c.dom from Common in another text. Without its own import, Main could find the Element of
     * javax.swing.text, which Common imports too.
     */
    @Test
    void tellsNoInheritedPackageImportWhenAnotherPackageHasAClassOfTheSameName(@TempDir Path project)
            throws Exception {
        writeProject(project, environment("""
                | import | javax.swing.text |
                |--------|------------------|
                | import | org.w3c.dom      |
                """), environment("""
                | dependency | Common        |
                |------------|---------------|
                | import     | org.w3c.dom.* |
                """), method("String nameOf(Element element)", "return element.toString();\n"));

        var found = summaries(check(project, false));

        assertTrue(found.stream().noneMatch(summary -> summary.contains("org.w3c.dom")), found::toString);
        assertTrue(found.stream().noneMatch(summary -> summary.contains("javax.swing.text")), found::toString);
    }

    /**
     * A module the check leaves out, such as one of another project, gets no messages. An import that a module gets
     * from it is not told about either.
     */
    @Test
    void checksOnlyTheModulesItKeeps(@TempDir Path project) throws Exception {
        writeProject(project, MAIN_RULES);

        var compiled = compile(project, null, false);
        var found = LintMessages.check(ImportUsageCheck.getInstance(),
                compiled,
                module -> "Main".equals(module.getModuleName()));

        assertEquals(List.of(), found);
    }

    /** Two modules include the same Environment table. Only one of them uses its import, so it gets no message. */
    @Test
    void tellsAboutAnIncludedImportOnlyWhenNoModuleNeedsIt(@TempDir Path project) throws Exception {
        writeIncludingProject(project);

        var found = summaries(check(project, false));

        assertEquals(List.of("No table of the project uses import 'java.util.concurrent'."), found);
    }

    /**
     * Modules A and B include the same Environment table, and no table uses its imports. A also gets java.time from
     * module Base, which it depends on, so it tells a warning about java.time. B can only tell that no table uses it.
     * The cell gets the less sure message.
     */
    @Test
    void tellsTheLessSureMessageAboutAnIncludedImport(@TempDir Path project) throws Exception {
        writeDescriptor(project, "Base", "A", "B");
        writeSharedImports(project);
        Files.writeString(Files.createDirectories(project.resolve("rules/Base")).resolve("Environment.md"),
                environment("""
                        | import | java.time |
                        |--------|-----------|
                        """));
        Files.writeString(Files.createDirectories(project.resolve("rules/A")).resolve("Environment.md"),
                environment("""
                        | dependency | Base                          |
                        |------------|-------------------------------|
                        | include    | ../../shared/Environment.xlsx |
                        """));
        Files.writeString(Files.createDirectories(project.resolve("rules/B")).resolve("Environment.md"),
                environment("""
                        | include | ../../shared/Environment.xlsx |
                        |---------|-------------------------------|
                        """));

        assertEquals(List.of(
                        "INFO No table of the project uses import 'java.time'.",
                        "INFO No table of the project uses import 'java.time'.",
                        "INFO No table of the project uses import 'java.util.concurrent'."),
                told(check(project, false)));
    }

    /** Writes a project of two modules: Common with the imports, Main with its own Environment and the rules. */
    private static void writeProject(Path project, String rules) throws Exception {
        writeProject(project, COMMON, MAIN_ENVIRONMENT, rules);
    }

    /** Writes a project of two modules: Common with an Environment table, Main with its own one and the rules. */
    private static void writeProject(Path project, String common, String mainEnvironment, String rules)
            throws Exception {
        writeDescriptor(project, "Common", "Main");
        Files.writeString(Files.createDirectories(project.resolve("rules/Common")).resolve("Environment.md"), common);
        var main = Files.createDirectories(project.resolve("rules/Main"));
        Files.writeString(main.resolve("Environment.md"), mainEnvironment);
        Files.writeString(main.resolve("rules.md"), rules);
    }

    /** Writes a project of one module Main: an Environment table of the given rows and one Method table. */
    private static void writeModule(Path project, String rows, String signature, String body) throws Exception {
        writeDescriptor(project, "Main");
        var main = Files.createDirectories(project.resolve("rules/Main"));
        Files.writeString(main.resolve("Environment.md"), environment(rows));
        Files.writeString(main.resolve("rules.md"), method(signature, body));
    }

    /**
     * Writes a project of two modules that include the same workbook of imports. Module A uses java.time, and module B
     * uses no import.
     */
    private static void writeIncludingProject(Path project) throws Exception {
        writeDescriptor(project, "A", "B");
        writeSharedImports(project);
        var include = environment("""
                | include | ../../shared/Environment.xlsx |
                |---------|-------------------------------|
                """);
        var a = Files.createDirectories(project.resolve("rules/A"));
        Files.writeString(a.resolve("Environment.md"), include);
        Files.writeString(a.resolve("rules.md"), method("String dayOf(LocalDate date)", "return date.toString();\n"));
        var b = Files.createDirectories(project.resolve("rules/B"));
        Files.writeString(b.resolve("Environment.md"), include);
        Files.writeString(b.resolve("rules.md"), method("String nothing()", "return \"none\";\n"));
    }

    /** Writes a workbook of an Environment table that imports java.time and java.util.concurrent. */
    private static void writeSharedImports(Path project) throws Exception {
        var shared = Files.createDirectories(project.resolve("shared")).resolve("Environment.xlsx");
        try (var book = new XSSFWorkbook(); var out = Files.newOutputStream(shared)) {
            var sheet = book.createSheet("Environment");
            sheet.createRow(0).createCell(0).setCellValue("Environment");
            var time = sheet.createRow(1);
            time.createCell(0).setCellValue("import");
            time.createCell(1).setCellValue("java.time");
            var concurrent = sheet.createRow(2);
            concurrent.createCell(0).setCellValue("import");
            concurrent.createCell(1).setCellValue("java.util.concurrent");
            book.write(out);
        }
    }

    /** Writes the descriptor of a project whose modules are the folders of the given names under rules. */
    private static void writeDescriptor(Path project, String... modules) throws Exception {
        var declared = new StringBuilder();
        for (var module : modules) {
            declared.append("""
                    <module>
                        <name>%s</name>
                        <rules-root path="rules/%s"/>
                    </module>
                    """.formatted(module, module));
        }
        Files.writeString(project.resolve("rules.xml"),
                "<project><name>Imports</name><modules>%s</modules></project>".formatted(declared));
    }

    /** A Markdown Environment table of the given rows. */
    private static String environment(String rows) {
        return """
                ---
                table: Environment
                ---

                """ + rows;
    }

    /** A Markdown Method table of the given signature and body. */
    private static String method(String signature, String body) {
        return """
                ---
                table: Method %s
                ---

                ```java
                %s```
                """.formatted(signature, body);
    }

    private static List<OpenLMessage> check(Path project, boolean executionMode)
            throws Exception {
        var compiled = compile(project, null, executionMode);
        assertFalse(compiled.hasErrors(), () -> compiled.getAllMessages().toString());
        return found(compiled);
    }

    /** The severities and the texts of the messages, in the order of the alphabet. */
    private static List<String> told(List<OpenLMessage> found) {
        return found.stream()
                .map(message -> message.getSeverity() + " " + message.getSummary())
                .sorted()
                .toList();
    }

    /** The messages of the check about every module. */
    private static List<OpenLMessage> found(CompiledOpenClass compiled) {
        return LintMessages.check(ImportUsageCheck.getInstance(), compiled, module -> true);
    }
}
