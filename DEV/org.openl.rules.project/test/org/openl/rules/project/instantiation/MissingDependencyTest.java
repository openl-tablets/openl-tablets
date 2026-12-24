package org.openl.rules.project.instantiation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.CompiledOpenClass;
import org.openl.dependency.CompiledDependency;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.project.instantiation.SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder;
import org.openl.rules.table.xls.XlsUrlParser;

/** A module that lacks a dependency keeps the mark of it, wherever the name of the dependency is written. */
class MissingDependencyTest {

    @TempDir
    private Path project;

    private void writeModule(String name, String formula) throws IOException {
        try (var workbook = new HSSFWorkbook(); var file = Files.newOutputStream(project.resolve(name + ".xls"))) {
            var sheet = workbook.createSheet();
            sheet.createRow(1).createCell(1).setCellValue("Method Double of%s()".formatted(name));
            sheet.createRow(2).createCell(1).setCellValue("return %s;".formatted(formula));
            workbook.write(file);
        }
    }

    private CompiledOpenClass compile() throws Exception {
        return new SimpleProjectEngineFactoryBuilder<>()
                .setProject(project.toString())
                .setExecutionMode(false)
                .build()
                .getCompiledOpenClass();
    }

    private static Stream<XlsModuleOpenClass> modulesOf(CompiledOpenClass project) {
        return ((XlsModuleOpenClass) project.getOpenClassWithErrors()).getDependencies()
                .stream()
                .map(CompiledDependency::getCompiledOpenClass)
                .map(module -> (XlsModuleOpenClass) module.getOpenClassWithErrors());
    }

    /** Each row of the name has its cell, and the name is told as missing only once. */
    @Test
    void keepsEachRowOfANameWrittenTwice() throws Exception {
        try (var workbook = new HSSFWorkbook(); var file = Files.newOutputStream(project.resolve("Main.xls"))) {
            var sheet = workbook.createSheet("Env");
            sheet.createRow(1).createCell(1).setCellValue("Environment");
            for (var i = 2; i < 4; i++) {
                var row = sheet.createRow(i);
                row.createCell(1).setCellValue("dependency");
                row.createCell(2).setCellValue("Nowhere");
            }
            workbook.write(file);
        }
        Files.writeString(project.resolve("rules.xml"), """
                <project>
                    <name>Twice</name>
                    <modules>
                        <module><name>Main</name><rules-root path="Main.xls"/></module>
                    </modules>
                </project>
                """);

        var compiled = compile();

        var cells = modulesOf(compiled)
                .flatMap(module -> module.getDependencyReferences().stream())
                .map(reference -> new XlsUrlParser(reference.node().getModule().getUri()).getCell())
                .toList();
        assertEquals(List.of("C3", "C4"), cells);
        assertEquals(1, compiled.getAllMessages()
                .stream()
                .filter(message -> message.getSummary().contains("Nowhere"))
                .count());
    }

    /** Two modules call each other by name, with no Environment row, so the second one cannot load the first. */
    @Test
    void keepsTheMarkOfADependencyNamedOnlyInAFormula() throws Exception {
        writeModule("First", "Second.ofSecond()");
        writeModule("Second", "First.ofFirst()");
        Files.writeString(project.resolve("rules.xml"), """
                <project>
                    <name>Circle</name>
                    <modules>
                        <module><name>First</name><rules-root path="First.xls"/></module>
                        <module><name>Second</name><rules-root path="Second.xls"/></module>
                    </modules>
                </project>
                """);

        var marked = modulesOf(compile())
                .filter(XlsModuleOpenClass::isDependencyMissing)
                .count();
        assertEquals(1, marked);
    }
}
