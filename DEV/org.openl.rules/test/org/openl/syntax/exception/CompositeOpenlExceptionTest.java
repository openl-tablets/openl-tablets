package org.openl.syntax.exception;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.message.OpenLMessage;
import org.openl.message.OpenLMessagesUtils;

/**
 * @author Yury Molchan
 */
class CompositeOpenlExceptionTest {

    private static final String SEPARATOR =
            "-------------------------------------------------------------------------------------";

    @Test
    void the_message_lists_the_summary_and_every_error_message() {
        var first = OpenLMessagesUtils.newErrorMessage("The type is not found");
        var second = OpenLMessagesUtils.newErrorMessage("The table is empty");

        var exception = new CompositeOpenlException("Module Rates is not compiled", null, List.of(first, second));

        assertEquals("Module Rates is not compiled\r\n" + "+++There are 2 exceptions\r\n"
                + "The type is not found\r\n" + SEPARATOR + "\r\n"
                + "The table is empty\r\n" + SEPARATOR + "\r\n", exception.getMessage());
        assertArrayEquals(new OpenLMessage[] {first, second}, exception.getErrorMessages());
        assertEquals(0, exception.getErrors().length);
    }

    @Test
    void an_exception_of_no_summary_and_no_messages_tells_their_count_only() {
        var exception = new CompositeOpenlException(null, null, null);

        assertEquals("+++There are 0 exceptions\r\n", exception.getMessage());
        assertEquals(0, exception.getErrorMessages().length);
    }
}
