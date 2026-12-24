package org.openl.studio.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.openl.rules.openapi.OpenApiReferenceGuard;

class OpenApiReferenceConfigurationTest {

    @AfterEach
    void tearDown() {
        OpenApiReferenceGuard.setAllowedHosts(null);
    }

    @Test
    void passesTheAllowedHostsToTheReaderOfOpenApiFiles() {
        new OpenApiReferenceConfiguration().allowHosts("schemas.example.com");

        var options = OpenApiReferenceGuard.parseOptions("no/such/openapi.json", null);

        assertEquals(List.of("schemas.example.com"), options.getRemoteRefAllowList());
    }
}
