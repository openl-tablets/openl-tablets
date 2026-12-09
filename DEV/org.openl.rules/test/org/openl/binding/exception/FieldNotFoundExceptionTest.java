package org.openl.binding.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import org.openl.types.java.JavaOpenClass;

/**
 * @author Yury Molchan
 */
class FieldNotFoundExceptionTest {

    @Test
    void messageWithoutType() {
        var exception = new FieldNotFoundException("Cannot find range start: ", "$A$1", null);

        assertEquals("Cannot find range start: Field '$A$1' is not found.", exception.getMessage());
    }

    @Test
    void messageWithType() {
        var exception = new FieldNotFoundException("", "size", JavaOpenClass.STRING);

        assertEquals("Field 'size' is not found in type 'java.lang.String'.", exception.getMessage());
    }
}
