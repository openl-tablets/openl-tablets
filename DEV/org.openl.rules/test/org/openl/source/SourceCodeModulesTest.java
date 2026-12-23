package org.openl.source;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.exception.OpenLCompilationException;
import org.openl.main.SourceCodeURLTool;
import org.openl.rules.lang.xls.Parser;
import org.openl.rules.source.impl.VirtualSourceCodeModule;
import org.openl.source.impl.CompositeSourceCodeModule;
import org.openl.source.impl.PathSourceCodeModule;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.source.impl.URLSourceCodeModule;
import org.openl.syntax.impl.IdentifierNode;
import org.openl.util.text.LocationUtils;

/**
 * A source is read through the type that fits its content: a text, a file, or neither.
 *
 * @author Yury Molchan
 */
class SourceCodeModulesTest {

    private static final String CELL = "file:/wb.xlsx?sheet=Main&cell=B2";

    @TempDir
    Path folder;

    @Test
    void aTextGivesItsCodeAndItsPlace() {
        var text = new StringSourceCodeModule("a + b", CELL);

        assertEquals("a + b", text.getCode());
        assertEquals(CELL, text.getUri());
    }

    @Test
    void aPartOfATextTellsWhereItStarts() {
        var part = new StringSourceCodeModule(new StringSourceCodeModule("= a + b", CELL), 2);

        assertEquals(2, part.getStartPosition());
        assertEquals("a + b", part.getCode());
        assertEquals(CELL, part.getUri());
        assertNotNull(part.getBaseModule());
    }

    @Test
    void aPartOfATextEndsWhereItIsTold() {
        var text = new StringSourceCodeModule("= a + b", CELL);

        assertEquals("a +", new StringSourceCodeModule(text, 2, 5).getCode());
        assertEquals("a +", new StringSourceCodeModule(text, 2, -2).getCode());
        assertNull(text.getBaseModule());
        assertEquals(0, text.getStartPosition());
    }

    @Test
    void joinedTextsAreATextOfTheFirstCell() {
        var body = new CompositeSourceCodeModule(new ITextSourceCodeModule[]{
            null,
            new StringSourceCodeModule("int a = 1;", CELL),
            new StringSourceCodeModule("return a;", "file:/wb.xlsx?sheet=Main&cell=B3")}, "\n");

        assertEquals("int a = 1;\nreturn a;\n", body.getCode());
        assertEquals(CELL, body.getUri());
    }

    @Test
    void aFileGivesItsBytes() throws IOException {
        var file = Files.writeString(folder.resolve("Bank Rating.md"), "# Bank Rating");
        var bytes = "# Bank Rating".getBytes(StandardCharsets.UTF_8);

        try (var content = new PathSourceCodeModule(file).getByteStream()) {
            assertArrayEquals(bytes, content.readAllBytes());
        }
        IBinarySourceCodeModule byUrl = new URLSourceCodeModule(file.toUri().toURL());
        try (var content = byUrl.getByteStream()) {
            assertArrayEquals(bytes, content.readAllBytes());
        }
        assertTrue(byUrl.getUri().endsWith("/Bank%20Rating.md"), byUrl.getUri());
        assertEquals(byUrl.getUri(), byUrl.getFileUri());
    }

    @Test
    void aMissingFileIsNotOpened() {
        var missing = new PathSourceCodeModule(folder.resolve("missing.xlsx"));

        assertThrows(RuntimeException.class, missing::getByteStream);
    }

    @Test
    void theGeneratedModuleHoldsNoContent() {
        var generated = new VirtualSourceCodeModule();

        IOpenSourceCodeModule source = generated;
        assertFalse(source instanceof ITextSourceCodeModule);
        assertFalse(source instanceof IBinarySourceCodeModule);
        assertEquals(VirtualSourceCodeModule.SOURCE_URI, generated.getUri());
        assertEquals(VirtualSourceCodeModule.SOURCE_URI, generated.getFileUri());
    }

    @Test
    void aTextIsParsedAsAModule() {
        var parsed = new Parser().parseAsModule(new StringSourceCodeModule("int f() { return 1; }", CELL));

        assertEquals(0, parsed.getErrors().length);
        assertNotNull(parsed.getTopNode());
    }

    @Test
    void aSourceWithoutATextIsNotParsedAsText() {
        var parsed = new Parser().parseAsModule(new VirtualSourceCodeModule());

        assertNull(parsed.getTopNode());
        assertEquals(1, parsed.getErrors().length);
        assertEquals("The source is not a text to parse.", parsed.getErrors()[0].getMessage());
        assertEquals(VirtualSourceCodeModule.SOURCE_URI, parsed.getErrors()[0].getSourceLocation());
    }

    @Test
    void aNodeTellsTheTextItWasParsedFrom() {
        var text = new StringSourceCodeModule("premium", CELL);
        var parsed = new IdentifierNode("identifier", LocationUtils.createTextInterval(0, 6), "premium", text);
        var ofFile = new IdentifierNode("identifier", null, "premium", new VirtualSourceCodeModule());

        assertSame(text, parsed.getTextModule());
        assertEquals("premium", parsed.getSourceCodeModule().getCode());
        assertThrows(IllegalStateException.class, ofFile::getTextModule);
        assertNotNull(ofFile.getModule());
    }

    @Test
    void anErrorOfASourceWithoutATextHasAPlaceAndNoCode() {
        var generated = new VirtualSourceCodeModule();
        var error = new OpenLCompilationException("Broken", null, null, generated);

        assertNull(error.getSourceCode());
        assertNull(error.getSourceRange());
        assertEquals(VirtualSourceCodeModule.SOURCE_URI, error.getSourceLocation());
        assertNull(SourceCodeURLTool.rangeOf(LocationUtils.createTextInterval(0, 3), generated));
    }

    @Test
    void anErrorAtAPlaceOfAFileIsPrintedWithoutCode() throws IOException {
        var file = Files.writeString(folder.resolve("rules.md"), "x");
        var error = new OpenLCompilationException("Broken",
                null,
                LocationUtils.createTextInterval(0, 0),
                new PathSourceCodeModule(file));

        var printed = error.toString();

        assertTrue(printed.contains("Broken"), printed);
        assertTrue(printed.contains("rules.md"), printed);
        assertFalse(printed.contains("Openl Code Fragment"), printed);
    }

    @Test
    void anErrorOfATextQuotesIt() {
        var error = new OpenLCompilationException("Broken",
                null,
                LocationUtils.createTextInterval(4, 4),
                new StringSourceCodeModule("a + b", CELL));

        assertEquals("a + b", error.getSourceCode());
        assertEquals(new SourceRange(CELL, "a + b", 4, 5), error.getSourceRange());
    }
}
