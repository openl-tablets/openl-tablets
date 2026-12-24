package org.openl.rules.ruleservice.spring;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.regex.Pattern;
import jakarta.servlet.http.HttpServletRequest;

import lombok.extern.slf4j.Slf4j;
import org.jose4j.jwa.AlgorithmConstraints;
import org.jose4j.jwk.HttpsJwks;
import org.jose4j.jwk.JsonWebKeySet;
import org.jose4j.jwt.consumer.JwtConsumer;
import org.jose4j.jwt.consumer.JwtConsumerBuilder;
import org.jose4j.keys.resolvers.HttpsJwksVerificationKeyResolver;
import org.jose4j.keys.resolvers.JwksVerificationKeyResolver;
import org.jose4j.keys.resolvers.VerificationKeyResolver;
import org.jose4j.lang.JoseException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import org.openl.rules.ruleservice.api.AuthorizationChecker;
import org.openl.rules.ruleservice.management.ServiceManager;
import org.openl.rules.ruleservice.servlet.RuleServicesFilter;
import org.openl.spring.config.ConditionalOnEnable;
import org.openl.util.CollectionUtils;
import org.openl.util.StringUtils;

/**
 * Check JWT with JWK and validate following claims: exp, iss, aud.
 * <p>
 * Every request needs a token, a request to {@code /admin/} included. Only the OpenAPI schema of a service is open.
 *
 * @author Yury Molchan
 */
@Component
@ConditionalOnEnable("ruleservice.authentication.enabled")
@Slf4j
public class JWTValidator implements AuthorizationChecker {

    private static final String BEARER = "Bearer ";
    private static final String REST_PUBLISHER = "RESTFUL";
    private static final Pattern TRAILING_SLASHES = Pattern.compile("/+$");


    private final JwtConsumer jwtConsumer;

    private final ObjectProvider<ServiceManager> serviceManager;

    @Autowired
    public JWTValidator(Environment env, ObjectProvider<ServiceManager> serviceManager)
            throws JoseException, IOException, URISyntaxException {
        this.serviceManager = serviceManager;
        var expectedIssuers = StringUtils.split(env.getProperty("ruleservice.authentication.iss"), ',');
        if (CollectionUtils.isEmpty(expectedIssuers)) {
            throw new IllegalArgumentException("The 'ruleservice.authentication.iss' property should contain an issuer id");
        }

        var jwkPropertyUrl = env.getProperty("ruleservice.authentication.jwks");
        if (StringUtils.isEmpty(jwkPropertyUrl)) {
            throw new IllegalArgumentException("The 'ruleservice.authentication.jwks' property should contain valid URL");
        }

        VerificationKeyResolver jwksResolver;
        if (jwkPropertyUrl.startsWith("https:")) {
            // This resolver do secure connection, correctly handles "cache-control" header, do caching of the keys,
            // and multi-thread safe.
            jwksResolver = new HttpsJwksVerificationKeyResolver(new HttpsJwks(jwkPropertyUrl));
        } else {
            try (var resource = new URI(jwkPropertyUrl).toURL().openStream()) {
                var json = new String(resource.readAllBytes(), StandardCharsets.UTF_8);
                var jwks = new JsonWebKeySet(json);
                jwksResolver = new JwksVerificationKeyResolver(jwks.getJsonWebKeys());
            }
        }

        this.jwtConsumer = new JwtConsumerBuilder()
                .setRequireExpirationTime() // the JWT must have an expiration time
                .setAllowedClockSkewInSeconds(30) // allow some leeway in validating time based claims to account for clock skew
                .setExpectedIssuer(env.getProperty("ruleservice.authentication.iss")) // whom the JWT needs to have been issued by
                .setExpectedAudience(StringUtils.split(env.getProperty("ruleservice.authentication.aud"), ',')) // to whom the JWT is intended for
                .setVerificationKeyResolver(jwksResolver) // verify the signature with the public key
                .setJwsAlgorithmConstraints(AlgorithmConstraints.DISALLOW_NONE) // allow all algorithms
                .build(); // create the JwtConsumer instance
    }

    @Override
    public boolean authorize(HttpServletRequest httpRequest) {
        var pathInfo = httpRequest.getPathInfo();
        // The OpenAPI schema of a service is available without authorization. The administration paths are not:
        // RuleServicesFilter serves the ones a probe asks before it comes here.
        // A request to the root of the application has no path: it is no schema.
        // A reshaped address, such as one with a ".." segment, is none either: its path can differ from the endpoint
        // that answers it.
        if (pathInfo != null && !RuleServicesFilter.isReshaped(httpRequest) && isOpenApiSchema(pathInfo)) {
            return true;
        }

        var credentials = httpRequest.getHeader("Authorization");
        if (credentials == null) {
            log.warn("Authorization header is not present.");
            return false;
        }
        if (!credentials.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
            log.warn("Bearer token is not present.");
            return false;
        }

        try {
            //  Validate the JWT and process it to the Claims
            var jwtClaims = jwtConsumer.processToClaims(credentials.substring(BEARER.length()));
            log.info("Authorized for JWT ID={}", jwtClaims.getJwtId());
        } catch (Exception e) {
            log.warn("Unexpected exception", e);
            return false;
        }

        return true;
    }

    /**
     * Tells whether the path is the address of the OpenAPI schema of a REST service, which is open. A path that only
     * ends like it, such as a call of a rule whose last path parameter is {@code openapi.json}, is not.
     */
    private boolean isOpenApiSchema(String pathInfo) {
        if (!pathInfo.endsWith("/openapi.json") && !pathInfo.endsWith("/openapi.yaml")) {
            return false;
        }
        var address = withoutTrailingSlashes(pathInfo.substring(0, pathInfo.lastIndexOf('/')));
        var manager = serviceManager.getIfAvailable();
        return manager != null && manager.getServices()
                .stream()
                .map(service -> service.getUrls().get(REST_PUBLISHER))
                .filter(Objects::nonNull)
                .anyMatch(url -> address.equals(withoutTrailingSlashes("/" + decode(url))));
    }

    private static String withoutTrailingSlashes(String path) {
        return TRAILING_SLASHES.matcher(path).replaceFirst("");
    }

    /** The URL of a service as the path of a request names it: the URL has its path segments encoded. */
    private static String decode(String url) {
        try {
            return new URI(url).getPath();
        } catch (URISyntaxException e) {
            return url;
        }
    }
}
