package org.openl.rules.calc.element;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SpreadsheetExpressionMarkerTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{ }",
            "{L}",
            "{Word}",
            "=1",
            "=A",
            "=Word"})
    void testEmptyBracket(String value) {
        assertTrue(SpreadsheetExpressionMarker.isFormula(value));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "=",
            "{word",
            "word}"})
    void testEmptyEqual(String value) {
        assertFalse(SpreadsheetExpressionMarker.isFormula(value));
    }
}
