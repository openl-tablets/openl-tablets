package org.openl.syntax.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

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
}
