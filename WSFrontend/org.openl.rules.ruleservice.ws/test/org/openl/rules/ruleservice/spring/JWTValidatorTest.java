package org.openl.rules.ruleservice.spring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;

import org.jose4j.jwk.JsonWebKeySet;
import org.jose4j.jwk.RsaJsonWebKey;
import org.jose4j.jwk.RsaJwkGenerator;
import org.jose4j.jws.AlgorithmIdentifiers;
import org.jose4j.jws.JsonWebSignature;
import org.jose4j.jwt.JwtClaims;
import org.jose4j.jwt.consumer.ErrorCodes;
import org.jose4j.jwt.consumer.InvalidJwtException;
import org.jose4j.jwt.consumer.JwtConsumerBuilder;
import org.jose4j.lang.JoseException;
import org.jspecify.annotations.Nullable;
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
        // The administration needs a token as well: the filter opens the probes before the validator is asked
        assertFalse(validator.authorize(request("/admin/services")));
        assertFalse(validator.authorize(request("/admin/ui/info")));
        assertFalse(validator.authorize(request("/admin/deploy/deployment")));
        assertFalse(validator.authorize(request("/admin/healthcheck/readiness")));
        // A rule with a path parameter whose value ends like the schema file
        assertFalse(validator.authorize(request("/REST/service/getRate/xopenapi.json")));
        assertFalse(validator.authorize(request("/REST/service/getRate/x-openapi.yaml")));
        assertFalse(validator.authorize(request("/REST/service/getRate/openapi.json")));
        assertFalse(validator.authorize(request("/REST/service/getRate/a/openapi.yaml")));
        assertFalse(validator.authorize(request("/REST/unknown/openapi.json")));
    }

    @Test
    void anAddressResolvedToTheOpenApiSchemaNeedsAToken(@TempDir Path tempDir) throws Exception {
        var jwks = Files.writeString(tempDir.resolve("jwks.json"), "{\"keys\":[]}");
        var env = new MockEnvironment().withProperty("ruleservice.authentication.iss", "issuer")
                .withProperty("ruleservice.authentication.aud", "audience")
                .withProperty("ruleservice.authentication.jwks", jwks.toUri().toString());
        var validator = new JWTValidator(env, servicesAt("REST/service"));
        var schema = "/REST/service/openapi.json";

        assertTrue(validator.authorize(request(schema, schema)));
        // The address as the client sent it calls a rule, though a servlet container resolves it to the schema
        assertFalse(validator.authorize(request("/REST/service/getRate/../openapi.json", schema)));
        assertFalse(validator.authorize(request("/REST/service/getRate;/../openapi.json", schema)));
        assertFalse(validator.authorize(request("/REST/service/getRate/%2e%2e/openapi.json", schema)));
        assertFalse(validator.authorize(request("/REST/service/getRate/..;/openapi.json", schema)));
        assertFalse(validator.authorize(request("/REST/service/openapi.json;x=y", schema)));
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

    @Test
    void aSignedTokenOfTheIssuerIsAccepted(@TempDir Path tempDir) throws Exception {
        var key = RsaJwkGenerator.generateJwk(2048);
        key.setKeyId("key-1");
        var validator = validator(tempDir, key, "issuer");

        assertTrue(validator.authorize(withToken(token(key, "issuer", "token-1", 10))));
        assertFalse(validator.authorize(withToken(token(key, "issuer", "token-2", -10))));
        assertFalse(validator.authorize(withToken(token(key, "stranger", "token-3", 10))));
        assertFalse(validator.authorize(withToken("not-a-token")));
    }

    @Test
    void aTokenOfAnyListedIssuerIsAccepted(@TempDir Path tempDir) throws Exception {
        var key = RsaJwkGenerator.generateJwk(2048);
        key.setKeyId("key-1");
        var validator = validator(tempDir, key, "https://first.example.com , https://second.example.com,");

        assertTrue(validator.authorize(withToken(token(key, "https://first.example.com", "token-1", 10))));
        assertTrue(validator.authorize(withToken(token(key, "https://second.example.com", "token-2", 10))));
        assertFalse(validator.authorize(withToken(token(key, "https://third.example.com", "token-3", 10))));
        assertFalse(validator.authorize(
                withToken(token(key, "https://first.example.com , https://second.example.com,", "token-4", 10))));
    }

    @Test
    void aRefusedTokenIsDescribedWithoutItsClaims() throws Exception {
        var key = RsaJwkGenerator.generateJwk(2048);
        var consumer = new JwtConsumerBuilder().setRequireExpirationTime()
                .setExpectedIssuer("issuer")
                .setExpectedAudience("audience")
                .setVerificationKey(key.getKey())
                .build();

        var expired = assertThrows(InvalidJwtException.class,
                () -> consumer.processToClaims(token(key, "stranger", "token-1", -10)));
        assertTrue(expired.getMessage().contains("john@example.com"));
        assertEquals("JWT is refused: error codes=[%d, %d], JWT ID=token-1".formatted(ErrorCodes.ISSUER_INVALID,
                ErrorCodes.EXPIRED), JWTValidator.refusal(expired));

        var forged = assertThrows(InvalidJwtException.class,
                () -> consumer.processToClaims(token(key, "issuer", "line\nbreak" + "x".repeat(100), -10)));
        assertEquals("JWT is refused: error codes=[%d], JWT ID=line_break%s".formatted(ErrorCodes.EXPIRED,
                "x".repeat(54)), JWTValidator.refusal(forged));

        var noId = assertThrows(InvalidJwtException.class,
                () -> consumer.processToClaims(token(key, "issuer", null, -10)));
        assertEquals("JWT is refused: error codes=[%d], JWT ID=null".formatted(ErrorCodes.EXPIRED),
                JWTValidator.refusal(noId));

        var garbage = assertThrows(InvalidJwtException.class, () -> consumer.processToClaims("not-a-token"));
        assertEquals("JWT is refused: error codes=[%d], JWT ID=null".formatted(ErrorCodes.MISCELLANEOUS),
                JWTValidator.refusal(garbage));
    }

    private static JWTValidator validator(Path tempDir, RsaJsonWebKey key, String issuers) throws Exception {
        var jwks = Files.writeString(tempDir.resolve("jwks.json"), new JsonWebKeySet(key).toJson());
        var env = new MockEnvironment().withProperty("ruleservice.authentication.iss", issuers)
                .withProperty("ruleservice.authentication.aud", "audience")
                .withProperty("ruleservice.authentication.jwks", jwks.toUri().toString());
        return new JWTValidator(env, servicesAt("REST/service"));
    }

    /** A signed token that expires in the given number of minutes; a negative number gives an expired one. */
    private static String token(RsaJsonWebKey key, String issuer, @Nullable String id, int expiresInMinutes)
            throws JoseException {
        var claims = new JwtClaims();
        claims.setIssuer(issuer);
        claims.setAudience("audience");
        claims.setExpirationTimeMinutesInTheFuture((float) expiresInMinutes);
        claims.setSubject("john");
        claims.setClaim("email", "john@example.com");
        if (id != null) {
            claims.setJwtId(id);
        }
        var jws = new JsonWebSignature();
        jws.setPayload(claims.toJson());
        jws.setKey(key.getPrivateKey());
        jws.setKeyIdHeaderValue(key.getKeyId());
        jws.setAlgorithmHeaderValue(AlgorithmIdentifiers.RSA_USING_SHA256);
        return jws.getCompactSerialization();
    }

    private static MockHttpServletRequest withToken(String token) {
        var request = request("/REST/service/getRate");
        request.addHeader("Authorization", "Bearer " + token);
        return request;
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
        return request(pathInfo, pathInfo);
    }

    /** A request sent to the address and resolved to the path by the servlet container. */
    private static MockHttpServletRequest request(String requestUri, String pathInfo) {
        var request = new MockHttpServletRequest("GET", requestUri);
        request.setPathInfo(pathInfo);
        return request;
    }
}
