package org.openl.studio.socket.controller;

import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ControllerAdvice;

@ControllerAdvice
@Slf4j
public class SocketExceptionControllerAdvice {

    /**
     * Sends the failure of a WebSocket message to the user who sent it.
     *
     * <p>A refusal of access is the user's own error. Any other failure is logged, since the server log is the only
     * place that keeps it.
     */
    @MessageExceptionHandler
    @SendToUser("/queue/errors")  // client must subscribe to /user/queue/errors
    public String handleAny(Throwable ex) {
        if (ex instanceof AccessDeniedException) {
            log.debug(ex.getMessage(), ex);
        } else {
            log.error("Failed to handle a WebSocket message.", ex);
        }
        return ex.getMessage();
    }

}
