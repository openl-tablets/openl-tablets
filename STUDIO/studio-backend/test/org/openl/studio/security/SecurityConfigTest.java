package org.openl.studio.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;

/**
 * Pins what is answered without a sign-in: the addresses the chain without security filters takes.
 *
 * @author Yury Molchan
 */
@SpringJUnitWebConfig(SecurityConfig.class)
class SecurityConfigTest {

    @Autowired
    private SecurityFilterChain staticResourcesFilterChain;

    @Test
    void theOpenLAndTheBuildInformationNeedNoSignIn() {
        assertTrue(isPublic("/rest", "/public/info/openl.json"));
        assertTrue(isPublic("/rest", "/public/info/build.json"));
        assertTrue(isPublic("/rest", "/settings"));
    }

    @Test
    void theSystemAndTheHttpInformationNeedASignIn() {
        assertFalse(isPublic("/rest", "/public/info/sys.json"));
        assertFalse(isPublic("/rest", "/public/info/http.json"));
        assertFalse(isPublic("/rest", "/public/other"));
        assertFalse(isPublic("/rest", "/projects"));
    }

    private boolean isPublic(String servletPath, String pathInfo) {
        var request = new MockHttpServletRequest("GET", servletPath + pathInfo);
        request.setServletPath(servletPath);
        request.setPathInfo(pathInfo);
        return staticResourcesFilterChain.matches(request);
    }
}
