package org.openl.studio.settings.model.constraint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;

import org.junit.jupiter.api.Test;

import org.openl.rules.webstudio.web.admin.security.ADAuthenticationSettings;
import org.openl.rules.webstudio.web.admin.security.Credentials;

/**
 * Checks the Active Directory settings by signing in to the server they name.
 */
class ADConnectionConstraintValidatorTest {

    private static ADAuthenticationSettings settings(String serverUrl, String user) {
        var settings = new ADAuthenticationSettings();
        settings.setDomain("example.com");
        settings.setServerUrl(serverUrl);
        settings.setSearchFilter("(&(objectClass=user)(userPrincipalName={0}))");
        if (user != null) {
            var encoded = Base64.getEncoder().encodeToString((user + ":secret").getBytes(StandardCharsets.UTF_8));
            settings.setCredentials(Credentials.decode(encoded));
        }
        return settings;
    }

    @Test
    void skipsTheCheckWithoutCredentials() {
        assertTrue(violations(settings("ldap://localhost:1", null)).isEmpty());
    }

    @Test
    void tellsAServerItCannotReach() {
        assertEquals(List.of("Connection to LDAP server failed"),
                violations(settings("ldap://localhost:1", "admin")));
    }

    @Test
    void tellsAnInvalidServerAddressAsWritten() {
        var url = "ldap://{jakarta.validation.constraints.NotNull.message}:1";

        assertEquals(List.of("Illegal character in authority at index 7: " + url), violations(settings(url, "admin")));
    }

    /** Validates the settings as Studio does and gives the messages of the connection check. */
    private static List<String> violations(ADAuthenticationSettings settings) {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            return factory.getValidator()
                    .validate(settings)
                    .stream()
                    .filter(v -> v.getConstraintDescriptor().getAnnotation() instanceof ADConnectionConstraint)
                    .map(ConstraintViolation::getMessage)
                    .toList();
        }
    }
}
