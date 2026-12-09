package org.openl.syntax.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.openl.syntax.ISyntaxNode;

/**
 * @author Yury Molchan
 */
class SyntaxNodeExceptionUtilsTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "null", value = {
            "class java.lang.String cannot be cast to class java.lang.Integer (java.lang.String and java.lang.Integer"
                    + " are in module java.base of loader 'bootstrap')"
                    + "|Class 'java.lang.String' cannot be cast to class 'java.lang.Integer'.",
            "java.lang.String cannot be cast to java.lang.Integer"
                    + "|Class 'java.lang.String' cannot be cast to class 'java.lang.Integer'.",
            "null|ClassCastException",
            "x|x",
            "Cannot cast java.lang.String to java.lang.Integer|Cannot cast java.lang.String to java.lang.Integer"})
    void class_cast_message(String message, String expected) {
        var cause = new ClassCastException(message);

        var error = SyntaxNodeExceptionUtils.createError(cause, (ISyntaxNode) null);

        assertEquals(expected, error.getMessage());
        assertSame(cause, error.getCause());
    }

    @Test
    void array_index_message_names_the_index() {
        var cause = assertThrows(ArrayIndexOutOfBoundsException.class, () -> {
            var values = new int[3];
            values[indexOf(5)] = 1;
        });

        var error = SyntaxNodeExceptionUtils.createError(cause, (ISyntaxNode) null);

        assertEquals("There is no index 5 in the sequence", error.getMessage());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "null", value = {
            "null|ArrayIndexOutOfBoundsException",
            "Index -1 out of bounds for length 0|There is no index -1 in the sequence",
            "Array index out of range: 7|There is no index 7 in the sequence",
            "x|x"})
    void array_index_message(String message, String expected) {
        var error = SyntaxNodeExceptionUtils.createError(new ArrayIndexOutOfBoundsException(message),
                (ISyntaxNode) null);

        assertEquals(expected, error.getMessage());
    }

    private static int indexOf(int index) {
        return index;
    }
}
