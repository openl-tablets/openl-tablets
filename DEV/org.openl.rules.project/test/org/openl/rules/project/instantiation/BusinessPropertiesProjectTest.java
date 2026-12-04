package org.openl.rules.project.instantiation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.message.OpenLMessage;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.project.instantiation.SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder;
import org.openl.rules.table.properties.model.PropertyModel;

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

    private SimpleProjectEngineFactory<Object> factory() {
        return new SimpleProjectEngineFactoryBuilder<>().setProject(workspace.resolve("main").toString())
            .setWorkspace(workspace.toString())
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
        try (var workbook = new XSSFWorkbook(); var output = Files.newOutputStream(workspace.resolve(name + "/rules.xlsx"))) {
            var sheet = workbook.createSheet("Rules");
            var rule = "main".equals(name) ? "greet" : "shared";
            writeTable(sheet, 1, rule, "Base");
            writeTable(sheet, 7, rule, "Deviation");
            workbook.write(output);
        }
    }

    /** Writes a rule that answers the origin it is written for. */
    private static void writeTable(org.apache.poi.ss.usermodel.Sheet sheet, int row, String rule, String origin) {
        var rows = new String[][]{ { "SimpleRules String " + rule + "()", "", "" },
                { "properties", "origin", origin },
                { "Result", "", "" },
                { origin, "", "" } };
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
