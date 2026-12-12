package org.openl.studio.socket.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

/**
 * @author Yury Molchan
 */
class SocketExceptionControllerAdviceTest {

    private final SocketExceptionControllerAdvice advice = new SocketExceptionControllerAdvice();

    @Test
    void refusalOfAccessIsSentToTheUser() {
        assertEquals("Access Denied", advice.handleAny(new AccessDeniedException("Access Denied")));
    }

    @Test
    void failureIsSentToTheUser() {
        assertEquals("The notification cannot be written",
                advice.handleAny(new IOException("The notification cannot be written")));
    }
}
