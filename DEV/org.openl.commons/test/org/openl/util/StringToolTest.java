package org.openl.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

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
}
