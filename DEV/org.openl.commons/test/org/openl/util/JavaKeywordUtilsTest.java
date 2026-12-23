package org.openl.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class JavaKeywordUtilsTest {

    @Test
    void tellsJavaKeywords() {
        assertTrue(JavaKeywordUtils.isJavaKeyword("class"));
        assertTrue(JavaKeywordUtils.isJavaKeyword("goto"));
        assertFalse(JavaKeywordUtils.isJavaKeyword("Class"));
        assertFalse(JavaKeywordUtils.isJavaKeyword("name"));
        assertFalse(JavaKeywordUtils.isJavaKeyword(null));
    }

    @ParameterizedTest
    @CsvSource(delimiterString = "->", value = {
            "premium -> premium",
            "Total Amount -> Total_Amount",
            "'  two  spaces ' -> _two_spaces_",
            "Amount (USD) -> Amount_USD",
            "'Net\t\r\n\f\u000B Premium' -> Net_Premium",
            "Net\u00A0Premium -> NetPremium",
            "' ' -> _",
            "$value -> $value",
            "1st Driver -> _1st_Driver",
            "class -> _class",
            "Class -> Class",
            "%% -> ''"})
    void makesAJavaIdentifier(String text, String identifier) {
        assertEquals(identifier, JavaKeywordUtils.toJavaIdentifier(text));
    }

    @Test
    void keepsAnEmptyOrMissingText() {
        assertEquals("", JavaKeywordUtils.toJavaIdentifier(""));
        assertNull(JavaKeywordUtils.toJavaIdentifier(null));
    }
}
