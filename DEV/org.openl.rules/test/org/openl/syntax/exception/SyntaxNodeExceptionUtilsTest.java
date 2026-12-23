package org.openl.syntax.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import groovy.lang.GroovyClassLoader;
import org.codehaus.groovy.control.CompilerConfiguration;
import org.codehaus.groovy.control.ErrorCollector;
import org.codehaus.groovy.control.MultipleCompilationErrorsException;
import org.codehaus.groovy.control.SourceUnit;
import org.codehaus.groovy.control.messages.ExceptionMessage;
import org.codehaus.groovy.control.messages.SimpleMessage;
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

    @Test
    void groovy_message_names_each_error_without_the_path_of_the_script() throws Exception {
        try (var loader = new GroovyClassLoader()) {
            var cause = assertThrows(MultipleCompilationErrorsException.class, () -> loader.parseClass("""
                    class Rates {
                        static MissingRate rate
                        static MissingBase base
                    }
                    """, "/srv/project/groovy/acme/Rates.groovy"));

            var error = SyntaxNodeExceptionUtils.createError(cause, (ISyntaxNode) null);

            assertEquals("""
                    Rates.groovy: 2: unable to resolve class MissingRate @ line 2, column 12.
                    Rates.groovy: 3: unable to resolve class MissingBase @ line 3, column 12.""", error.getMessage());
            assertSame(cause, error.getCause());
        }
    }

    /** Groovy gives the full path of the script for the first error and a stack trace for the second one. */
    @Test
    void groovy_message_of_an_error_without_a_place_has_no_path_and_no_stack_trace() {
        var configuration = new CompilerConfiguration();
        var errors = new ErrorCollector(configuration);
        var script = new SourceUnit("/srv/project/groovy/acme/Calc.groovy", "", configuration, null, errors);
        errors.addErrorAndContinue(new SimpleMessage("The extension 'nope.groovy' was not found.", script));
        errors.addErrorAndContinue(new ExceptionMessage(new IllegalStateException("acme.Gone"), false, script));
        var cause = new MultipleCompilationErrorsException(errors);

        var error = SyntaxNodeExceptionUtils.createError(cause, (ISyntaxNode) null);

        assertEquals("""
                Calc.groovy: The extension 'nope.groovy' was not found.
                General error during %s: acme.Gone""".formatted(script.getPhaseDescription()), error.getMessage());
    }

    private static int indexOf(int index) {
        return index;
    }
}
