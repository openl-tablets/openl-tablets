package org.openl.rules.ruleservice.spring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.IOException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.junit.jupiter.api.Test;

import org.openl.rules.ruleservice.core.ExceptionType;
import org.openl.rules.ruleservice.publish.jaxrs.JAXRSErrorResponse;

class WebApplicationExceptionMapperTest {

    private final WebApplicationExceptionMapper mapper = new WebApplicationExceptionMapper();

    @Test
    void keepsAResponseThatHasABody() {
        var answer = Response.status(409).entity("Already exists").build();

        assertSame(answer, mapper.toResponse(new WebApplicationException(answer)));
    }

    @Test
    void wrapsTheMessageOfAnErrorIntoJson() {
        var response = mapper.toResponse(new NotFoundException("Service 'rating' is not found"));

        assertEquals(404, response.getStatus());
        assertEquals(MediaType.APPLICATION_JSON_TYPE, response.getMediaType());
        assertEquals(new JAXRSErrorResponse("Service 'rating' is not found", ExceptionType.SYSTEM),
                response.getEntity());
    }

    @Test
    void keepsTheHeadersOfTheResponse() {
        var answer = Response.status(405).header("Allow", "GET").build();

        var response = mapper.toResponse(new WebApplicationException("Not allowed", answer));

        assertEquals(405, response.getStatus());
        assertEquals("GET", response.getHeaderString("Allow"));
        assertEquals(new JAXRSErrorResponse("Not allowed", ExceptionType.SYSTEM), response.getEntity());
    }

    @Test
    void tellsTheMessageOfTheCause() {
        var error = new WebApplicationException(new IOException("Stream is closed"), 400);

        var response = mapper.toResponse(error);

        assertEquals(400, response.getStatus());
        assertEquals(new JAXRSErrorResponse("Stream is closed", ExceptionType.SYSTEM), response.getEntity());
    }

    @Test
    void namesTheErrorThatHasNoMessage() {
        var response = mapper.toResponse(new WebApplicationException(new IllegalStateException(), 503));

        assertEquals(503, response.getStatus());
        assertEquals(new JAXRSErrorResponse("java.lang.IllegalStateException", ExceptionType.SYSTEM),
                response.getEntity());
    }
}
