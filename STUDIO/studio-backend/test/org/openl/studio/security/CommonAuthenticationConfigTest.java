package org.openl.studio.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.session.SessionRegistryImpl;

/**
 * Pins where a visitor is sent after signing in, and what becomes of the session a single sign-on signs in to.
 *
 * <p>The API is served by a servlet mapped at {@code /rest/*}, so a call to it arrives with {@code /rest} as
 * the servlet path and the rest as the path info — which is what the matcher reads. The WebSocket handshake is
 * mapped exactly at {@code /ws}, so it arrives as a servlet path alone. A screen is served by the catch-all page
 * servlet, so it arrives as a servlet path of its own.
 *
 * @author Yury Molchan
 */
class CommonAuthenticationConfigTest {

    private final CommonAuthenticationConfig config = new CommonAuthenticationConfig();

    @Test
    void aScreenIsRememberedSoTheSignInReturnsToIt() {
        assertNotNull(savedRequestFor("/projects", null), "a screen must be remembered across the sign-in");
    }

    @Test
    void anApiCallIsNotRemembered() {
        // Answering an expired session on an API call must not make the sign-in land on JSON
        // instead of a screen.
        assertNull(savedRequestFor("/rest", "/projects"), "an API call must not be remembered");
        assertNull(savedRequestFor("/ws", null), "a WebSocket handshake must not be remembered");
    }

    @Test
    void aSingleSignOnGivesTheSessionANewIdAndRecordsIt() {
        var registry = new SessionRegistryImpl();
        var request = new MockHttpServletRequest("GET", "/login/oauth2/code/webstudio");
        var session = request.getSession();
        session.setAttribute("kept", "value");
        var planted = session.getId();
        var user = new TestingAuthenticationToken("jdoe", null, List.of());

        config.sessionAuthenticationStrategy(registry).onAuthentication(user, request, new MockHttpServletResponse());

        var signedIn = request.getSession(false);
        assertNotNull(signedIn);
        assertNotEquals(planted, signedIn.getId(), "the id given before the sign-in must open nothing after it");
        assertEquals("value", signedIn.getAttribute("kept"), "the session must keep what it held");
        assertEquals(1, registry.getAllSessions("jdoe", false).size());
        assertEquals(signedIn.getId(), registry.getAllSessions("jdoe", false).getFirst().getSessionId());
    }

    @Test
    void aSingleSignOnIsNotSentWhereARequestParameterNames() throws Exception {
        var request = new MockHttpServletRequest("GET", "/login/oauth2/code/webstudio");
        request.setParameter("from", "https://elsewhere.example/");
        var response = new MockHttpServletResponse();

        config.authenticationSuccessHandler()
                .onAuthenticationSuccess(request, response, new TestingAuthenticationToken("jdoe", null, List.of()));

        assertEquals("/", response.getRedirectedUrl(), "a parameter must not lead the user to another site");
    }

    private Object savedRequestFor(String servletPath, String pathInfo) {
        var cache = config.httpSessionRequestCache();
        var request = new MockHttpServletRequest("GET", servletPath + (pathInfo == null ? "" : pathInfo));
        request.setServletPath(servletPath);
        request.setPathInfo(pathInfo);
        var response = new MockHttpServletResponse();
        cache.saveRequest(request, response);
        return cache.getRequest(request, response);
    }
}
