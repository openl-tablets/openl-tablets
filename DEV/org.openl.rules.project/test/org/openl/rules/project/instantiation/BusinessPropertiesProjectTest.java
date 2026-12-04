package org.openl.rules.project.instantiation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.message.OpenLMessage;
import org.openl.message.Severity;
import org.openl.rules.context.DefaultRulesRuntimeContext;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.project.instantiation.SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.testmethod.TestUnitsResults;
import org.openl.rules.vm.SimpleRulesVM;
import org.openl.types.IOpenClass;

/**
 * Checks that a project is compiled with the business properties of its folder and of the projects it depends on.
 *
 * <p>The projects hold two versions of one rule, of the origins Base and Deviation. The built-in priority prefers
 * the Deviation; a project that turns the rule of the origin over gets the Base.
 */
class BusinessPropertiesProjectTest {

    @TempDir
    private Path workspace;

    @BeforeEach
    void writeProjects() throws IOException {
        writeProject("shared", "");
        writeProject("main", "<dependencies><dependency><name>shared</name></dependency></dependencies>");
    }

    @Test
    void projectWithNoFolderTakesTheBuiltInProperties() throws Exception {
        var factory = factory();

        assertEquals("Deviation", greet(factory));
        assertSame(PropertyModel.builtIn(), module(factory).getPropertyModel());
    }

    @Test
    void projectTakesThePriorityOfItsFolder() throws Exception {
        write("main/business-properties/priority.conf", "min origin\n");
        var factory = factory();

        assertEquals("Base", greet(factory));
        assertNotSame(PropertyModel.builtIn(), module(factory).getPropertyModel());
    }

    @Test
    void projectTakesThePropertiesOfItsDependency() throws Exception {
        write("shared/business-properties/priority.conf", "min origin\n");
        write("shared/business-properties/channel.properties", "WEB=Web\n");
        var factory = factory();

        assertEquals("Base", greet(factory));
        assertTrue(module(factory).getPropertyModel().dimension("channel") != null);
    }

    @Test
    void projectDecidesOverItsDependency() throws Exception {
        write("shared/business-properties/priority.conf", "min origin\n");
        write("main/business-properties/priority.conf", "max origin\n");

        assertEquals("Deviation", greet(factory()));
    }

    @Test
    void mistakeOfAFileIsAnErrorOfTheCompilation() throws Exception {
        write("main/business-properties/priority.conf", "first origin\n");

        var messages = factory().getCompiledOpenClass().getAllMessages().stream().map(OpenLMessage::getSummary).toList();

        assertTrue(messages.contains("business-properties/priority.conf:1: 'first origin' is not a rule. "
                + "A rule is 'max', 'min' or 'specific' and the name of a property."), messages::toString);
    }

    @Test
    void propertyOfAProjectTellsTheVersionsOfATableApart() throws Exception {
        write("main/business-properties/channel.properties", "~displayName=Sales channel\nWEB=Web\nAGENT=Agent\n");
        writeWorkbook("main", "greet", "channel", "WEB", "AGENT");
        var factory = factory();

        assertEquals(List.of(), errors(factory));
        assertEquals("WEB", greet(factory, "WEB"));
        assertEquals("AGENT", greet(factory, "AGENT"));
    }

    @Test
    void propertyOfADependencyIsTakenByTheProject() throws Exception {
        write("shared/business-properties/channel.properties", "WEB=Web\nAGENT=Agent\n");
        writeWorkbook("main", "greet", "channel", "WEB", "AGENT");
        var factory = factory();

        assertEquals(List.of(), errors(factory));
        assertEquals("AGENT", greet(factory, "AGENT"));
    }

    @Test
    void testTableFillsTheAttributeOfAProjectInItsContext() throws Exception {
        write("main/business-properties/channel.properties", "WEB=Web\nAGENT=Agent\n");
        writeWorkbook("main", "greet", "channel", "WEB", "AGENT");
        writeTest("main", "channel", "WEB", "AGENT");
        var factory = factory(false);
        var module = module(factory);
        var env = new SimpleRulesVM().getRuntimeEnv();

        var results = (TestUnitsResults) module.getMethod("greetTest", IOpenClass.EMPTY)
            .invoke(module.newInstance(env), new Object[0], env);

        assertEquals(List.of(), errors(factory));
        assertEquals(2, results.getNumberOfTestUnits());
        assertEquals(0, results.getNumberOfFailures());
    }

    @Test
    void attributeNoProjectDeclaresIsAnErrorOfATestTable() throws Exception {
        writeWorkbook("main", "greet", "origin", "Base", "Deviation");
        writeTest("main", "channel", "Base", "Deviation");

        var errors = errors(factory(false));

        assertTrue(errors.stream().anyMatch(error -> error.contains("'channel' is not found")), errors::toString);
    }

    @Test
    void propertyNoProjectDeclaresIsAnError() throws Exception {
        writeWorkbook("main", "greet", "channel", "WEB", "AGENT");

        var errors = errors(factory());

        assertTrue(errors.stream().anyMatch(error -> error.contains("'channel' is not found")), errors::toString);
    }

    private static List<String> errors(SimpleProjectEngineFactory<Object> factory) throws Exception {
        return factory.getCompiledOpenClass()
            .getAllMessages()
            .stream()
            .filter(message -> message.getSeverity() == Severity.ERROR)
            .map(OpenLMessage::getSummary)
            .toList();
    }

    /** Calls the rule with a context of the channel. */
    private static Object greet(SimpleProjectEngineFactory<Object> factory, String channel) throws Exception {
        var module = module(factory);
        var env = new SimpleRulesVM().getRuntimeEnv();
        var context = new DefaultRulesRuntimeContext();
        context.setValue("channel", channel);
        env.setContext(context);
        var method = module.getMethod("greet", IOpenClass.EMPTY);
        return method.invoke(module.newInstance(env), new Object[0], env);
    }

    private SimpleProjectEngineFactory<Object> factory() {
        return factory(true);
    }

    /** Test tables are compiled only when the project is not compiled for execution. */
    private SimpleProjectEngineFactory<Object> factory(boolean executionMode) {
        return new SimpleProjectEngineFactoryBuilder<>().setProject(workspace.resolve("main").toString())
            .setWorkspace(workspace.toString())
            .setExecutionMode(executionMode)
            .build();
    }

    private static String greet(SimpleProjectEngineFactory<Object> factory) throws Exception {
        var instance = factory.newInstance();
        return (String) factory.getInterfaceClass().getMethod("greet").invoke(instance);
    }

    private static XlsModuleOpenClass module(SimpleProjectEngineFactory<Object> factory) throws Exception {
        return (XlsModuleOpenClass) factory.getCompiledOpenClass().getOpenClassWithErrors();
    }

    private void writeProject(String name, String dependencies) throws IOException {
        write(name + "/rules.xml", """
                <project>
                    <name>%s</name>
                    <modules>
                        <module>
                            <name>%s-rules</name>
                            <rules-root path="rules.xlsx"/>
                        </module>
                    </modules>
                    %s
                </project>
                """.formatted(name, name, dependencies));
        writeWorkbook(name, "main".equals(name) ? "greet" : "shared", "origin", "Base", "Deviation");
    }

    /** Writes two versions of a rule that differ by a property; each answers the value it is written for. */
    private void writeWorkbook(String project, String rule, String property, String first, String second)
            throws IOException {
        var file = workspace.resolve(project + "/rules.xlsx");
        try (var workbook = new XSSFWorkbook(); var output = Files.newOutputStream(file)) {
            var sheet = workbook.createSheet("Rules");
            writeTable(sheet, 1, rule, property, first);
            writeTable(sheet, 7, rule, property, second);
            workbook.write(output);
        }
    }

    /** Adds a test of the rule to the workbook of a project; each case sets one attribute of the context. */
    private void writeTest(String project, String attribute, String first, String second) throws IOException {
        var file = workspace.resolve(project + "/rules.xlsx");
        try (var workbook = new XSSFWorkbook(Files.newInputStream(file))) {
            writeTestTable(workbook.getSheetAt(0), 20, "greet", attribute, first, second);
            try (var output = Files.newOutputStream(file)) {
                workbook.write(output);
            }
        }
    }

    private static void writeTestTable(Sheet sheet, int row, String rule, String attribute, String... expected) {
        var header = sheet.createRow(row);
        header.createCell(1).setCellValue("Test " + rule + " " + rule + "Test");
        sheet.addMergedRegion(new CellRangeAddress(row, row, 1, 2));
        var rows = new String[][]{ { "_context_." + attribute, "_res_" }, { "Channel", "Result" } };
        for (var i = 0; i < rows.length + expected.length; i++) {
            var line = sheet.createRow(row + 1 + i);
            var cells = i < rows.length ? rows[i] : new String[]{ expected[i - rows.length], expected[i - rows.length] };
            line.createCell(1).setCellValue(cells[0]);
            line.createCell(2).setCellValue(cells[1]);
        }
    }

    private static void writeTable(Sheet sheet, int row, String rule, String property, String value) {
        var rows = new String[][]{ { "SimpleRules String " + rule + "()", "", "" },
                { "properties", property, value },
                { "Result", "", "" },
                { value, "", "" } };
        for (var i = 0; i < rows.length; i++) {
            var line = sheet.createRow(row + i);
            for (var j = 0; j < rows[i].length; j++) {
                line.createCell(j + 1).setCellValue(rows[i][j]);
            }
            if (rows[i][1].isEmpty()) {
                sheet.addMergedRegion(new CellRangeAddress(row + i, row + i, 1, 3));
            }
        }
    }

    private void write(String file, String text) throws IOException {
        var path = workspace.resolve(file);
        Files.createDirectories(path.getParent());
        Files.writeString(path, text);
    }
}
