package org.openl.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class StringToolTest {

    @Test
    void encodesASpaceAsPercentTwenty() {
        assertEquals("Claim%20Rules%2Bv2.zip", StringTool.encodeURL("Claim Rules+v2.zip"));
        assertEquals("%D0%B8%2F%3F", StringTool.encodeURL("и/?"));
    }

    @Test
    void decodesWhatItEncodes() {
        var text = "Claim Rules+v2 и/?&=";
        assertEquals(text, StringTool.decodeURL(StringTool.encodeURL(text)));
        assertEquals("a b", StringTool.decodeURL("a+b"));
    }

    @Test
    void leavesABlankTextAsItIs() {
        assertNull(StringTool.encodeURL(null));
        assertEquals("", StringTool.encodeURL(""));
        assertEquals("  ", StringTool.encodeURL("  "));
        assertNull(StringTool.decodeURL(null));
        assertEquals(" ", StringTool.decodeURL(" "));
    }


    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Main.xlsx | Main.xlsx",
            "Bank Rating.xlsx | Bank%20Rating.xlsx",
            "a+b.xlsx | a%2Bb.xlsx",
            "rules/main.xlsx | rules%2Fmain.xlsx",
            "x?y&z=1#2 | x%3Fy%26z%3D1%232",
            "\"a\";b | %22a%22%3Bb",
            "Prämie €.xlsx | Pr%C3%A4mie%20%E2%82%AC.xlsx"})
    void encodesATextAsAPartOfAnAddress(String text, String encoded) {
        assertEquals(encoded, StringTool.encodeURL(text));
        assertEquals(text, StringTool.decodeURL(encoded));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t"})
    void keepsABlankTextAsItIs(String blank) {
        assertEquals(blank, StringTool.encodeURL(blank));
        assertEquals(blank, StringTool.decodeURL(blank));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"a+b | a b", "a%20b | a b", "a%2Bb | a+b"})
    void decodesAPlusAsASpace(String encoded, String text) {
        assertEquals(text, StringTool.decodeURL(encoded));
    }

    @Test
    void keepsNoTextAsNone() {
        assertNull(StringTool.encodeURL(null));
        assertNull(StringTool.decodeURL(null));
    }
}
