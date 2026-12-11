package org.openl.rules.ruleservice.spring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import jakarta.ws.rs.core.MediaType;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import org.openl.exception.OpenLUserRuntimeException;
import org.openl.rules.ruleservice.core.ExceptionType;
import org.openl.rules.ruleservice.core.RuleServiceWrapperException;
import org.openl.rules.ruleservice.publish.jaxrs.JAXRSErrorResponse;

class RuleServiceExceptionMapperTest {

    private final RuleServiceExceptionMapper mapper = new RuleServiceExceptionMapper();

    @Test
    void answersAValidationErrorAsUnprocessable() {
        var response = mapper.toResponse(new RuleServiceWrapperException("Age is out of range", ExceptionType.VALIDATION));

        assertEquals(422, response.getStatus());
        assertEquals(MediaType.APPLICATION_JSON_TYPE, response.getMediaType());
        assertEquals(new JAXRSErrorResponse("Age is out of range", ExceptionType.VALIDATION), response.getEntity());
    }

    @Test
    void answersABadRequestAsBadRequest() {
        var response = mapper.toResponse(new RuleServiceWrapperException("Unknown currency", ExceptionType.BAD_REQUEST));

        assertEquals(400, response.getStatus());
        assertEquals(MediaType.APPLICATION_JSON_TYPE, response.getMediaType());
        assertEquals(new JAXRSErrorResponse("Unknown currency", ExceptionType.BAD_REQUEST), response.getEntity());
    }

    @Test
    void answersTheBodyOfAUserErrorAsUnprocessable() {
        var error = RuleServiceWrapperException.create(new OpenLUserRuntimeException("E-17", "Driver is too young"),
                null);

        var response = mapper.toResponse(error);

        assertEquals(422, response.getStatus());
        assertEquals(MediaType.APPLICATION_JSON_TYPE, response.getMediaType());
        var body = assertInstanceOf(OpenLUserRuntimeException.UserCodedMessage.class, response.getEntity());
        assertEquals("E-17", body.code);
        assertEquals("Driver is too young", body.message);
    }

    @ParameterizedTest
    @EnumSource(value = ExceptionType.class, names = {"SYSTEM", "RULES_RUNTIME", "COMPILATION"})
    void answersAServerErrorWithItsMessage(ExceptionType type) {
        var response = mapper.toResponse(new RuleServiceWrapperException("Failed", type));

        assertEquals(500, response.getStatus());
        assertEquals(MediaType.APPLICATION_JSON_TYPE, response.getMediaType());
        assertEquals(new JAXRSErrorResponse("Failed", type), response.getEntity());
    }
}
