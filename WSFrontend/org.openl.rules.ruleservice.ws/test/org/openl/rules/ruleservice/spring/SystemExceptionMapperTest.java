package org.openl.rules.ruleservice.spring;

import static org.junit.jupiter.api.Assertions.assertEquals;

import jakarta.ws.rs.core.MediaType;

import org.junit.jupiter.api.Test;

import org.openl.rules.ruleservice.core.ExceptionType;
import org.openl.rules.ruleservice.publish.jaxrs.JAXRSErrorResponse;

class SystemExceptionMapperTest {

    @Test
    void answersTheRootCauseAsAServerError() {
        var error = new IllegalStateException("Failed to invoke", new ArithmeticException("/ by zero"));

        var response = new SystemExceptionMapper().toResponse(error);

        assertEquals(500, response.getStatus());
        assertEquals(MediaType.APPLICATION_JSON_TYPE, response.getMediaType());
        assertEquals(new JAXRSErrorResponse("ArithmeticException: / by zero", ExceptionType.SYSTEM),
                response.getEntity());
    }
}
