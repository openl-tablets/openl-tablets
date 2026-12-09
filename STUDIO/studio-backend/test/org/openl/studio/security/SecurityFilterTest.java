package org.openl.studio.security;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.web.WebAttributes;

/**
 * @author Yury Molchan
 */
class SecurityFilterTest {

    @Test
    void failedCheckIsLoggedOnceForTheSession() {
        var session = new MockHttpSession();
        session.setAttribute(WebAttributes.AUTHENTICATION_EXCEPTION,
                new AuthenticationServiceException("The user directory is unavailable"));

        SecurityFilter.logAuthenticationError(requestOf(session));

        assertNull(session.getAttribute(WebAttributes.AUTHENTICATION_EXCEPTION),
                "a later request of the session must not log the same failure again");
    }

    @Test
    void wrongCredentialsAreKept() {
        var session = new MockHttpSession();
        var failure = new BadCredentialsException("Bad credentials");
        session.setAttribute(WebAttributes.AUTHENTICATION_EXCEPTION, failure);

        SecurityFilter.logAuthenticationError(requestOf(session));

        assertSame(failure, session.getAttribute(WebAttributes.AUTHENTICATION_EXCEPTION));
    }

    @Test
    void requestWithoutSessionIsIgnored() {
        var request = new MockHttpServletRequest();

        SecurityFilter.logAuthenticationError(request);

        assertNull(request.getSession(false));
    }

    private static MockHttpServletRequest requestOf(MockHttpSession session) {
        var request = new MockHttpServletRequest();
        request.setSession(session);
        return request;
    }
}
