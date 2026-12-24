package org.openl.rules.spring.openapi.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import org.openl.rules.openapi.OpenAPIConfiguration;
import org.openl.rules.spring.openapi.service.OpenApiSpringMvcReaderImpl;

/**
 * Checks that the OpenAPI schema of OpenL Studio is generated once, apart from the schema of a project.
 *
 * @author Yury Molchan
 */
class OpenApiControllerTest {

    @BeforeEach
    void receiveARequest() {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
    }

    @AfterEach
    void endTheRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void theSchemaIsGeneratedOnceUnderTheLockOfTheProjectSchemas() {
        var reader = mock(OpenApiSpringMvcReaderImpl.class);
        var locked = new AtomicBoolean();
        when(reader.read()).thenAnswer(invocation -> {
            locked.set(Thread.holdsLock(OpenAPIConfiguration.class));
            return "{}";
        });
        var controller = new OpenApiController(reader);

        assertEquals("{}", controller.openApi());
        assertEquals("{}", controller.openApi());

        assertTrue(locked.get());
        assertFalse(Thread.holdsLock(OpenAPIConfiguration.class));
        verify(reader, times(1)).read();
    }
}
