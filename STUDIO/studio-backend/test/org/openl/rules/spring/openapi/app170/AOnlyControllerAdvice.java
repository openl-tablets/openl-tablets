package org.openl.rules.spring.openapi.app170;

import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

/**
 * An advice restricted to one controller: its error responses belong to the operations of that controller only.
 */
@ControllerAdvice(assignableTypes = AController.class)
public class AOnlyControllerAdvice {

    @ExceptionHandler(IllegalStateException.class)
    @ApiResponse(responseCode = "418", description = "I'm a teapot")
    public ResponseEntity<Void> handleIllegalState(IllegalStateException e) {
        return null;
    }
}
