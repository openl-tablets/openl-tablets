package org.openl.rules.lang.xls;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.OpenL;
import org.openl.classloader.OpenLClassLoader;
import org.openl.engine.OpenLManager;
import org.openl.message.OpenLMessage;
import org.openl.rules.vm.SimpleRulesVM;
import org.openl.source.impl.URLSourceCodeModule;
import org.openl.xls.Parser;
import org.openl.xls.RulesCompileContext;

class XlsBinderTest {

    /** The binder keeps the OpenL of a module between its compilations, and the errors of the imports with it. */
    @Test
    void tellsTheErrorOfAnImportEachTimeTheModuleIsCompiled(@TempDir Path project) throws Exception {
        var groovy = Files.createDirectories(project.resolve("groovy"));
        Files.writeString(Files.createDirectories(groovy.resolve("acme")).resolve("Calc.groovy"),
                "package acme\nclass Calc {\n");
        var module = project.resolve("Main.xlsx");
        try (var book = new XSSFWorkbook(); var out = Files.newOutputStream(module)) {
            var sheet = book.createSheet("Environment");
            sheet.createRow(0).createCell(0).setCellValue("Environment");
            var row = sheet.createRow(1);
            row.createCell(0).setCellValue("import");
            row.createCell(1).setCellValue("acme.Calc");
            book.write(out);
        }
        var openl = new OpenL();
        openl.setParser(new Parser());
        openl.setBinder(new XlsBinder(new RulesCompileContext()));
        openl.setVm(new SimpleRulesVM());

        var expected = List.of("Calc.groovy: 2: Missing '}' @ line 2, column 13.");
        assertEquals(expected, compile(openl, module, groovy));
        assertEquals(expected, compile(openl, module, groovy));
    }

    private static List<String> compile(OpenL openl, Path module, Path classes) throws Exception {
        var thread = Thread.currentThread();
        var parent = thread.getContextClassLoader();
        try (var loader = new OpenLClassLoader(new URL[]{classes.toUri().toURL()}, parent)) {
            thread.setContextClassLoader(loader);
            var source = new URLSourceCodeModule(module.toUri().toURL());
            return OpenLManager.compileModuleWithErrors(openl, source, false, null, null)
                    .getAllMessages()
                    .stream()
                    .map(OpenLMessage::getSummary)
                    .toList();
        } finally {
            thread.setContextClassLoader(parent);
        }
    }
}
