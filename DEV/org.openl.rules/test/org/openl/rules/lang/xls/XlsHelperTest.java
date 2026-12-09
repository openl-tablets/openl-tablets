package org.openl.rules.lang.xls;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.rules.lang.xls.syntax.WorkbookSyntaxNode;
import org.openl.rules.lang.xls.syntax.XlsModuleSyntaxNode;
import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.rules.source.impl.VirtualSourceCodeModule;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.types.IOpenClass;
import org.openl.types.java.JavaOpenClass;

class XlsHelperTest {

    @Test
    void recognizesKnownTableHeaders() {
        assertTrue(XlsHelper.isKnownTableHeader("Datatype"));
        assertTrue(XlsHelper.isKnownTableHeader("Rules"));
        assertTrue(XlsHelper.isKnownTableHeader("Spreadsheet"));
        // only the first token decides the type
        assertTrue(XlsHelper.isKnownTableHeader("Datatype Greeting"));
        assertTrue(XlsHelper.isKnownTableHeader("Rules void greeting(int hour)"));
        // keyword aliases are recognized too
        assertTrue(XlsHelper.isKnownTableHeader("DT void rule()"));
        assertTrue(XlsHelper.isKnownTableHeader("Calc result"));
        assertTrue(XlsHelper.isKnownTableHeader("Test greeting"));
    }

    @Test
    void rejectsUnknownTableHeaders() {
        assertFalse(XlsHelper.isKnownTableHeader("Foo"));
        assertFalse(XlsHelper.isKnownTableHeader("NotATable bar"));
        assertFalse(XlsHelper.isKnownTableHeader("42"));
        assertFalse(XlsHelper.isKnownTableHeader(""));
        assertFalse(XlsHelper.isKnownTableHeader("   "));
        assertFalse(XlsHelper.isKnownTableHeader(null));
    }

    @Test
    void namesAModuleAfterItsWorkbookOrItsFolder() {
        assertEquals("Main", moduleNameOf("file:/projects/Pricing/rules/Main.xlsx"));
        // A dot in the name of a folder is no extension
        assertEquals("Rates.v2", moduleNameOf("file:/projects/Pricing/rules/Rates.v2/"));
        assertEquals("VirtualModule", moduleNameOf(VirtualSourceCodeModule.SOURCE_URI));
        // An address is read as written, with a space in it as well
        assertEquals("Main", moduleNameOf("file:/C:/My Rules/Main.xlsx"));
        assertEquals("UndefinedXlsType", moduleNameOf("rules/Main.xlsx"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"SmartRules Collect as Integer", "SmartRules Collect as Integer and"})
    void headerCutShortAfterCollectAsFailsOnlyItsTable(String header, @TempDir Path dir) throws IOException {
        var file = dir.resolve("Rules.xlsx");
        try (var book = new XSSFWorkbook(); var out = Files.newOutputStream(file)) {
            var sheet = book.createSheet("Rules");
            sheet.createRow(0).createCell(0).setCellValue(header);
            sheet.createRow(1).createCell(0).setCellValue("A");
            sheet.createRow(4).createCell(0).setCellValue("SmartRules String hello(Integer a)");
            var titles = sheet.createRow(5);
            titles.createCell(0).setCellValue("A");
            titles.createCell(1).setCellValue("Result");
            var rule = sheet.createRow(6);
            rule.createCell(0).setCellValue("1");
            rule.createCell(1).setCellValue("one");
            book.write(out);
        }
        var compiled = new RulesEngineFactory<>(file.toUri().toURL()).getCompiledOpenClass();

        assertTrue(compiled.hasErrors());
        var module = compiled.getOpenClassWithErrors();
        assertNotNull(module.getMethod("hello", new IOpenClass[]{JavaOpenClass.getOpenClass(Integer.class)}));
    }

    private static String moduleNameOf(String uri) {
        var source = new StringSourceCodeModule("", uri);
        return XlsHelper.getModuleName(new XlsModuleSyntaxNode(new WorkbookSyntaxNode[0], source, List.of()));
    }
}
