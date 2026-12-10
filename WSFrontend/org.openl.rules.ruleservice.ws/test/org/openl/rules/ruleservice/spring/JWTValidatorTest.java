package org.openl.rules.ruleservice.spring;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;

class JWTValidatorTest {

    @Test
    void onlyTheOpenApiSchemaPassesWithoutAToken(@TempDir Path tempDir) throws Exception {
        var jwks = Files.writeString(tempDir.resolve("jwks.json"), "{\"keys\":[]}");
        var env = new MockEnvironment().withProperty("ruleservice.authentication.iss", "issuer")
                .withProperty("ruleservice.authentication.aud", "audience")
                .withProperty("ruleservice.authentication.jwks", jwks.toUri().toString());
        var validator = new JWTValidator(env);

        assertTrue(validator.authorize(request("/REST/service/openapi.json")));
        assertTrue(validator.authorize(request("/REST/service/openapi.yaml")));
        assertTrue(validator.authorize(request("/admin/services")));
        // A rule with a path parameter whose value ends like the schema file
        assertFalse(validator.authorize(request("/REST/service/getRate/xopenapi.json")));
        assertFalse(validator.authorize(request("/REST/service/getRate/x-openapi.yaml")));
    }

    private static MockHttpServletRequest request(String pathInfo) {
        var request = new MockHttpServletRequest("GET", pathInfo);
        request.setPathInfo(pathInfo);
        return request;
    }
}
