package org.openl.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TableNameCheckerTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "a$c",
            "_ac",
            "a2c"})
    void testWithLegalSign(String value) {
        assertFalse(TableNameChecker.isInvalidJavaIdentifier(value));
    }

    @Test
    void testWithBrackets() {
        assertTrue(TableNameChecker.isInvalidJavaIdentifier("ac()"));

        assertTrue(TableNameChecker.isInvalidJavaIdentifier("ac([}{])ac"));
    }

    @Test
    void testStartsWithNumber() {
        assertTrue(TableNameChecker.isInvalidJavaIdentifier("2ac134"));
    }

    @Test
    void testIllegalSign() {
        assertTrue(TableNameChecker.isInvalidJavaIdentifier("tes/?s"));
    }

    @Test
    void testNonLatinSymbols() {
        assertFalse(TableNameChecker.isInvalidJavaIdentifier("мояПеременная"));
        assertFalse(TableNameChecker.isInvalidJavaIdentifier("мойМетод"));

        assertFalse(TableNameChecker.isInvalidJavaIdentifier("αMethod"));
        assertFalse(TableNameChecker.isInvalidJavaIdentifier("εβδομάδα"));
    }

    @Test
    void supplementaryCharacters() {
        assertFalse(TableNameChecker.isInvalidJavaIdentifier("𝑥𝟙"));
        assertTrue(TableNameChecker.isInvalidJavaIdentifier("a😀"));
    }

    @Test
    void indexOfInvalidChar() {
        assertEquals(-1, TableNameChecker.indexOfInvalidChar("$a:$b", 1, 2));
        assertEquals(1, TableNameChecker.indexOfInvalidChar("a\u0301", 1, 2));
        assertEquals(4, TableNameChecker.indexOfInvalidChar("𝑥𝟙×", 0, 5));
    }

    @Test
    void testNullAndEmptyString() {
        assertTrue(TableNameChecker.isInvalidJavaIdentifier(null));
        assertTrue(TableNameChecker.isInvalidJavaIdentifier(""));
    }

    @Test
    void emptyCharacters() {
        assertFalse(TableNameChecker.isValidJavaIdentifier("       af"));
    }
}
