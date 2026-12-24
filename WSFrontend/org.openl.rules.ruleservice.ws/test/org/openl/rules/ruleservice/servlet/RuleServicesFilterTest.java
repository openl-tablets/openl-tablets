package org.openl.rules.ruleservice.servlet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class RuleServicesFilterTest {

    @Test
    void staticResourceIsFoundEachTime() throws Exception {
        var filter = new RuleServicesFilter();
        for (var i = 0; i < 2; i++) {
            try (var stream = filter.openStaticResource("/favicon.svg")) {
                assertNotNull(stream);
            }
        }
        assertTrue(filter.absentStaticPaths.isEmpty());
    }

    @Test
    void pathGoingUpOpensNoStaticResource() {
        var filter = new RuleServicesFilter();

        assertNull(filter.openStaticResource("/folder/../favicon.svg"));
        assertNull(filter.openStaticResource("favicon.svg"));
    }

    @Test
    void pathWithoutStaticResourceIsKeptAsAbsent() {
        var filter = new RuleServicesFilter();

        assertNull(filter.openStaticResource("/service/method"));
        assertNull(filter.openStaticResource("/service/method"));
        assertEquals(Set.of("/service/method"), filter.absentStaticPaths);
    }

    @Test
    void absentPathsStartOverWhenTooMany() {
        var filter = new RuleServicesFilter();
        for (var i = 0; i < RuleServicesFilter.MAX_ABSENT_STATIC_PATHS; i++) {
            filter.absentStaticPaths.add("/kept/" + i);
        }

        assertNull(filter.openStaticResource("/service/method"));
        assertEquals(Set.of("/service/method"), filter.absentStaticPaths);
    }

    @Test
    void onlyTheProbesOfAdministrationSkipAuthorization() {
        assertTrue(skipsAuthorization("/admin/healthcheck/readiness"));
        assertTrue(skipsAuthorization("/admin/healthcheck/startup"));
        assertTrue(skipsAuthorization("/admin/info/sys.json"));
        assertTrue(skipsAuthorization("/admin/info/openl.json"));
        assertTrue(skipsAuthorization("/admin/info/build.json"));
        assertTrue(skipsAuthorization("/admin/config/application.properties"));
        // Behind a context path and a servlet path
        assertTrue(skipsAuthorization("/ws/admin/info/sys.json", "/admin/info/sys.json"));

        assertFalse(skipsAuthorization("/admin/services"));
        assertFalse(skipsAuthorization("/admin/services/deployment/project/errors/"));
        assertFalse(skipsAuthorization("/admin/ui/info"));
        assertFalse(skipsAuthorization("/admin/swagger-ui.json"));
        assertFalse(skipsAuthorization("/admin/deploy"));
        assertFalse(skipsAuthorization("/admin/deploy/deployment.zip"));
        assertFalse(skipsAuthorization("/admin/info/../deploy/deployment"));
        assertFalse(skipsAuthorization("/admin/info"));
        assertFalse(skipsAuthorization("/service/admin/info/method"));
        assertFalse(skipsAuthorization("/index.html"));
    }

    @Test
    void anAddressResolvedToAProbeOfAdministrationNeedsAuthorization() {
        // The address as the client sent it, and the open path a servlet container resolves it to
        assertFalse(skipsAuthorization("/admin/deploy/../info/x", "/admin/info/x"));
        assertFalse(skipsAuthorization("/admin/deploy/./../info/x", "/admin/info/x"));
        assertFalse(skipsAuthorization("/admin/deploy;/../info/x", "/admin/info/x"));
        assertFalse(skipsAuthorization("/admin/deploy/%2e%2e/info/x", "/admin/info/x"));
        assertFalse(skipsAuthorization("/admin/deploy/%2E%2e/info/x", "/admin/info/x"));
        assertFalse(skipsAuthorization("/admin/deploy/..;/info/x", "/admin/info/x"));
        assertFalse(skipsAuthorization("/admin/deploy/..;a=b/info/x", "/admin/info/x"));
        assertFalse(skipsAuthorization("/admin/services/;/../info/x", "/admin/info/x"));
        assertFalse(skipsAuthorization("/admin/deploy%2f..%2finfo/x", "/admin/info/x"));
        assertFalse(skipsAuthorization("/admin/deploy/..%5c/info/x", "/admin/info/x"));
        assertFalse(skipsAuthorization("/admin/deploy\\..\\info/x", "/admin/info/x"));
        assertFalse(skipsAuthorization("/admin/info/sys.json;x=y", "/admin/info/sys.json"));
        assertFalse(skipsAuthorization("/ws/admin/deploy/../info/x", "/admin/info/x"));
        assertFalse(skipsAuthorization("/admin/info/x/..", "/admin/info/"));
    }

    @Test
    void anAddressWithDotsInsideANameIsNotReshaped() {
        assertFalse(RuleServicesFilter.isReshaped(new MockHttpServletRequest("GET", "/admin/info/sys.json")));
        assertFalse(RuleServicesFilter.isReshaped(new MockHttpServletRequest("GET", "/REST/a..b/.hidden/c.../x")));
        assertFalse(RuleServicesFilter.isReshaped(new MockHttpServletRequest("GET", "/REST/Auto%20Rating//x")));

        assertTrue(RuleServicesFilter.isReshaped(new MockHttpServletRequest("GET", "/REST/service/..")));
        assertTrue(RuleServicesFilter.isReshaped(new MockHttpServletRequest("GET", "/REST/./service")));
        assertTrue(RuleServicesFilter.isReshaped(new MockHttpServletRequest("GET", "/REST/service;v=1/x")));
        assertTrue(RuleServicesFilter.isReshaped(new MockHttpServletRequest("GET", "/REST/a%5Cb")));
    }

    private static boolean skipsAuthorization(String path) {
        return skipsAuthorization(path, path);
    }

    /** Asks the filter about a request sent to the address and resolved to the path by the servlet container. */
    private static boolean skipsAuthorization(String requestUri, String path) {
        return RuleServicesFilter.skipAuthorization(new MockHttpServletRequest("GET", requestUri), path);
    }

    @Test
    void isAllowedPath() {
        assertFalse(RuleServicesFilter.isAllowedPath(""));
        assertFalse(RuleServicesFilter.isAllowedPath("file"));
        assertFalse(RuleServicesFilter.isAllowedPath("file.txt"));
        assertFalse(RuleServicesFilter.isAllowedPath("path/file.txt"));
        assertFalse(RuleServicesFilter.isAllowedPath("//file"));
        assertFalse(RuleServicesFilter.isAllowedPath(".file"));
        assertFalse(RuleServicesFilter.isAllowedPath("/.file"));
        assertFalse(RuleServicesFilter.isAllowedPath("/./file"));
        assertFalse(RuleServicesFilter.isAllowedPath("/../file"));
        assertFalse(RuleServicesFilter.isAllowedPath("/file..txt"));
        assertFalse(RuleServicesFilter.isAllowedPath("/%2E/file.txt"));
        assertFalse(RuleServicesFilter.isAllowedPath("/path%2Epath/file.txt"));
        assertFalse(RuleServicesFilter.isAllowedPath("/%2E%2E/file.txt"));
        assertFalse(RuleServicesFilter.isAllowedPath("%2File.txt"));
        assertFalse(RuleServicesFilter.isAllowedPath("/%44File.txt"));

        assertTrue(RuleServicesFilter.isAllowedPath("/file"));
        assertTrue(RuleServicesFilter.isAllowedPath("/file.txt"));
        assertTrue(RuleServicesFilter.isAllowedPath("/path/file.txt"));
        assertTrue(RuleServicesFilter.isAllowedPath("/path/file.txt.gz"));
        assertTrue(RuleServicesFilter.isAllowedPath("/path/path.ext/file.txt.gz"));
    }
}
