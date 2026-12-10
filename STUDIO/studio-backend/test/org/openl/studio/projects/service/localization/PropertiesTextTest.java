package org.openl.studio.projects.service.localization;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.io.StringReader;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.util.PropertiesUtils;

class PropertiesTextTest {

    @Test
    void writesAPlainMessageAsItIs() {
        assertEquals("greeting = Hello, World!", PropertiesText.line("greeting", "Hello, World!", " = "));
        assertEquals("greeting:Hello", PropertiesText.line("greeting", "Hello", ":"));
    }

    @Test
    void writesAKeyWithoutText() {
        assertEquals("greeting", PropertiesText.line("greeting", null, " = "));
        assertEquals("greeting = ", PropertiesText.line("greeting", "", " = "));
    }

    @Test
    void escapesControlCharactersAndBackslashes() {
        assertEquals("path = C:\\\\rules\\tTab\\nLine\\rReturn\\fFeed",
                PropertiesText.line("path", "C:\\rules\tTab\nLine\rReturn\fFeed", " = "));
    }

    @Test
    void escapesTheWhitespacesReadingDrops() {
        assertEquals("key = \\  two leading, two trailing\\ \\ ",
                PropertiesText.line("key", "  two leading, two trailing  ", " = "));
        assertEquals("key = \\u2003em space", PropertiesText.line("key", "\u2003em space", " = "));
    }

    @Test
    void escapesTheSeparatorsAndTheCommentMarksOfAKey() {
        assertEquals("a\\:b\\=c = text", PropertiesText.line("a:b=c", "text", " = "));
        assertEquals("\\#hash = text", PropertiesText.line("#hash", "text", " = "));
        assertEquals("\\!bang = text", PropertiesText.line("!bang", "text", " = "));
        assertEquals("in#side = a = b", PropertiesText.line("in#side", "a = b", " = "));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "plain",
            "  leading spaces",
            "trailing spaces  ",
            "\ttab first",
            "line\nbreak",
            "back\\slash \\u0041 not an escape",
            "   ",
            "\u2003\u2003",
            "#not a comment",
            "a = b : c"})
    void writesATextThatReadsBackAsItIs(String text) throws IOException {
        assertEquals(text, readText(PropertiesText.line("key", text, " = ")));
        assertEquals(text, readText(PropertiesText.line("key", text, "=")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "plain.key",
            "key with spaces",
            " leading",
            "trailing ",
            "a:b",
            "a=b",
            "#hash",
            "!bang",
            "tab\tkey",
            "back\\slash"})
    void writesAKeyThatReadsBackAsItIs(String key) throws IOException {
        var entries = PropertiesUtils.readEntries(new StringReader(PropertiesText.line(key, "text", " = ")));
        assertEquals(1, entries.size());
        assertEquals(key, entries.getFirst().key());
        assertEquals("text", entries.getFirst().value());

        entries = PropertiesUtils.readEntries(new StringReader(PropertiesText.line(key, null, " = ")));
        assertEquals(key, entries.getFirst().key());
        assertNull(entries.getFirst().value());
    }

    private static String readText(String line) throws IOException {
        var entries = PropertiesUtils.readEntries(new StringReader(line));
        assertEquals(1, entries.size(), line);
        assertEquals("key", entries.getFirst().key(), line);
        return entries.getFirst().value();
    }
}
