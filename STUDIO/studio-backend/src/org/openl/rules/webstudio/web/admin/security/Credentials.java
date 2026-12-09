package org.openl.rules.webstudio.web.admin.security;

import java.nio.charset.StandardCharsets;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
@Schema(implementation = String.class)
public class Credentials {

    @Getter
    @Parameter(description = "Login to check the connection to the LDAP server. It will not be saved anywhere.", example = "admin")
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private final String username;

    @Getter
    @Parameter(description = "Password to check the connection to the LDAP server. It will not be saved anywhere.", example = "admin")
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private final String password;

    @JsonCreator
    public static Credentials decode(String encoded) {
        var decoded = new String(java.util.Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
        // A password may hold a colon: only the first one ends the username, as in HTTP Basic authentication.
        var parts = decoded.split(":", 2);
        if (parts.length != 2) {
            // The value is the password in plain text once decoded, so it is not repeated.
            throw new IllegalArgumentException("Invalid credentials value: a username and a password are expected.");
        }
        return new Credentials(parts[0], parts[1]);
    }
}
