package org.openl.rules.table.xls;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Reads the workbook, the sheet and the cells an address of a table or a cell names.
 */
class XlsUrlParserTest {

    @TempDir
    private Path dir;
    private File folder;

    @BeforeEach
    void setUp() throws IOException {
        folder = dir.toFile().getCanonicalFile();
    }

    private String workbook(String encodedName) {
        return folder.toPath().resolve("rules").toUri() + "/" + encodedName;
    }

    @Test
    void readsTheWorkbookTheSheetAndTheRange() {
        var url = new XlsUrlParser(workbook("My%20Rules.xlsx") + "?sheet=Main%20Sheet&range=B3:D12");

        assertEquals(new File(folder, "rules").getPath(), url.getWbPath());
        assertEquals("My Rules.xlsx", url.getWbName());
        assertEquals("Main Sheet", url.getWsName());
        assertEquals("B3:D12", url.getRange());
        assertEquals("B3", url.getCell());
    }

    @Test
    void readsACellAsARangeOfItself() {
        var url = new XlsUrlParser(workbook("Rules.xlsx") + "?sheet=Main&cell=C5");

        assertEquals("C5", url.getCell());
        assertEquals("C5", url.getRange());
    }

    @Test
    void readsAWorkbookWithoutASheet() {
        var url = new XlsUrlParser(workbook("Rules.xlsx"));

        assertEquals("Rules.xlsx", url.getWbName());
        assertNull(url.getWsName());
        assertNull(url.getRange());
        assertNull(url.getCell());
    }

    @Test
    void keepsThePlusSignsOfTheNamesOfTheWorkbookAndTheSheet() {
        var name = "Rules+2024.xlsx";
        var uri = new File(folder, name).toURI() + "?sheet=" + "A%2BB";

        var url = new XlsUrlParser(uri);

        assertEquals(name, url.getWbName());
        assertEquals("A+B", url.getWsName());
    }

    @Test
    void readsTheSheetNamesThatHoldTheCharactersOfTheAddress() {
        var url = new XlsUrlParser(workbook("Rules.xlsx") + "?sheet=Q%26A%3D1%3F&range=A1:B2");

        assertEquals("Q&A=1?", url.getWsName());
        assertEquals("A1:B2", url.getRange());
    }

    @Test
    void readsTheVirtualGridOfGeneratedTables() {
        var url = new XlsUrlParser("null?sheet=Dispatchers&range=A1:B2");

        assertEquals("/unexistingPath/", url.getWbPath());
        assertEquals("unexistingSourceFile.xls", url.getWbName());
        assertEquals("Dispatchers", url.getWsName());
    }

    @Test
    void givesTheAddressOfTheFileStillEncoded() {
        var file = workbook("My%20Rules.xlsx");

        assertEquals(file, XlsUrlParser.fileUriOf(file + "?sheet=Main&cell=A1"));
        assertEquals(file, XlsUrlParser.fileUriOf(file));
    }

    @Test
    void tellsWhetherTwoTablesOfASheetOverlap() {
        var table = new XlsUrlParser(workbook("Rules.xlsx") + "?sheet=Main&range=B3:D12");

        assertTrue(table.intersects(new XlsUrlParser(workbook("Rules.xlsx") + "?sheet=Main&range=D12:E20")));
        assertTrue(table.intersects(new XlsUrlParser(workbook("Rules.xlsx") + "?sheet=Main&cell=C5")));
        assertFalse(table.intersects(new XlsUrlParser(workbook("Rules.xlsx") + "?sheet=Main&range=E3:F12")));
        assertFalse(table.intersects(new XlsUrlParser(workbook("Rules.xlsx") + "?sheet=Other&range=B3:D12")));
        assertFalse(table.intersects(new XlsUrlParser(workbook("Other.xlsx") + "?sheet=Main&range=B3:D12")));
        assertFalse(table.intersects(new XlsUrlParser(workbook("Rules.xlsx") + "?sheet=Main")));
    }
}
