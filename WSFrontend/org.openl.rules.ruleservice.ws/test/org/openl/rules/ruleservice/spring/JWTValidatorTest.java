package org.openl.rules.ruleservice.spring;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;

import org.openl.rules.common.impl.CommonVersionImpl;
import org.openl.rules.ruleservice.core.DeploymentDescription;
import org.openl.rules.ruleservice.core.OpenLService;
import org.openl.rules.ruleservice.management.ServiceManager;

class JWTValidatorTest {

    @Test
    void onlyTheOpenApiSchemaPassesWithoutAToken(@TempDir Path tempDir) throws Exception {
        var jwks = Files.writeString(tempDir.resolve("jwks.json"), "{\"keys\":[]}");
        var env = new MockEnvironment().withProperty("ruleservice.authentication.iss", "issuer")
                .withProperty("ruleservice.authentication.aud", "audience")
                .withProperty("ruleservice.authentication.jwks", jwks.toUri().toString());
        var validator = new JWTValidator(env, servicesAt("REST/service", "REST/Auto%20Rating/Main%20Project", "REST/slash/"));

        assertTrue(validator.authorize(request("/REST/service/openapi.json")));
        assertTrue(validator.authorize(request("/REST/service/openapi.yaml")));
        assertTrue(validator.authorize(request("/REST/Auto Rating/Main Project/openapi.json")));
        assertTrue(validator.authorize(request("/REST/slash/openapi.json")));
        assertTrue(validator.authorize(request("/REST/slash//openapi.yaml")));
        assertTrue(validator.authorize(request("/admin/services")));
        // A rule with a path parameter whose value ends like the schema file
        assertFalse(validator.authorize(request("/REST/service/getRate/xopenapi.json")));
        assertFalse(validator.authorize(request("/REST/service/getRate/x-openapi.yaml")));
        assertFalse(validator.authorize(request("/REST/service/getRate/openapi.json")));
        assertFalse(validator.authorize(request("/REST/service/getRate/a/openapi.yaml")));
        assertFalse(validator.authorize(request("/REST/unknown/openapi.json")));
    }

    @Test
    void aRequestWithoutAPathNeedsAToken(@TempDir Path tempDir) throws Exception {
        var jwks = Files.writeString(tempDir.resolve("jwks.json"), "{\"keys\":[]}");
        var env = new MockEnvironment().withProperty("ruleservice.authentication.iss", "issuer")
                .withProperty("ruleservice.authentication.aud", "audience")
                .withProperty("ruleservice.authentication.jwks", jwks.toUri().toString());
        var validator = new JWTValidator(env, servicesAt("REST/service"));

        assertFalse(validator.authorize(new MockHttpServletRequest("POST", "/")));
    }

    @SuppressWarnings("unchecked")
    private static ObjectProvider<ServiceManager> servicesAt(String... urls) {
        var services = Arrays.stream(urls).map(url -> {
            var service = new OpenLService.OpenLServiceBuilder().setName(url)
                    .setDeployPath(url)
                    .setDeployment(new DeploymentDescription("deployment", new CommonVersionImpl("1")))
                    .build(s -> {
                    });
            service.setUrls(Map.of("RESTFUL", url));
            return service;
        }).toList();
        var manager = mock(ServiceManager.class);
        when(manager.getServices()).thenReturn(services);
        ObjectProvider<ServiceManager> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(manager);
        return provider;
    }

    private static MockHttpServletRequest request(String pathInfo) {
        var request = new MockHttpServletRequest("GET", pathInfo);
        request.setPathInfo(pathInfo);
        return request;
    }
}
