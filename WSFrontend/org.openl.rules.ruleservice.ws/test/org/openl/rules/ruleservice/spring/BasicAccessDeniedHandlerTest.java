package org.openl.rules.ruleservice.spring;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.Test;

class BasicAccessDeniedHandlerTest {

    private final BasicAccessDeniedHandler handler = new BasicAccessDeniedHandler();
    private final HttpServletRequest request = mock(HttpServletRequest.class);
    private final HttpServletResponse response = mock(HttpServletResponse.class);

    @Test
    void asksForCredentialsWhenTheRequestHasNone() {
        handler.handle(request, response);

        verify(response).setStatus(401);
        verify(response).addHeader("WWW-Authenticate", "Basic");
    }

    @Test
    void forbidsTheRequestWhenItsCredentialsAreNotEnough() {
        when(request.getHeader("Authorization")).thenReturn("Basic dXNlcjp1c2Vy");

        handler.handle(request, response);

        verify(response).setStatus(403);
        verify(response, never()).addHeader(anyString(), anyString());
    }
}
