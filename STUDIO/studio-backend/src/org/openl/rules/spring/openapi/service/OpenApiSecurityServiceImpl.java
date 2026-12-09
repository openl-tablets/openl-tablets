package org.openl.rules.spring.openapi.service;

import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * OpenAPI Security schema service
 *
 * @author Vladyslav Pikus
 */
@Service
public class OpenApiSecurityServiceImpl {

    private static final String BASIC_AUTH = "basicAuth";

    /** Whether the users sign in with a name and a password, which the API then takes as basic authentication. */
    private final boolean basicAuth;

    public OpenApiSecurityServiceImpl(@Value("${user.mode}") String userMode) {
        basicAuth = "ad".equals(userMode) || "multi".equals(userMode);
    }

    /**
     * Resolves security schema if present
     *
     * @param apiContext curren OpenAPI context
     */
    public void generateGlobalSecurity(OpenApiContext apiContext) {
        if (basicAuth) {
            apiContext.getOpenAPI().addSecurityItem(new SecurityRequirement().addList(BASIC_AUTH));
            apiContext.getComponents()
                    .addSecuritySchemes(BASIC_AUTH,
                            new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("basic"));
        }
    }

}
