package org.openl.rules.ruleservice.servlet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.Test;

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
