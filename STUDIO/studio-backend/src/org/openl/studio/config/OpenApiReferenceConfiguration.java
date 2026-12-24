package org.openl.studio.config;

import org.jspecify.annotations.NullMarked;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import org.openl.rules.openapi.OpenApiReferenceGuard;

/**
 * Tells the reader of OpenAPI files which remote hosts a {@code $ref} may lead to.
 *
 * <p>The hosts come from the {@code openapi.ref.allowed.hosts} setting. They apply to every OpenAPI file OpenL
 * Studio reads: an imported one, the one tables are generated from and the one a project is reconciled with.
 *
 * @author Yury Molchan
 */
@NullMarked
@Configuration
public class OpenApiReferenceConfiguration {

    @Autowired
    void allowHosts(@Value("${" + OpenApiReferenceGuard.ALLOWED_HOSTS_PROPERTY + ":}") String hosts) {
        OpenApiReferenceGuard.setAllowedHosts(hosts);
    }
}
