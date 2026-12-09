package org.openl.rules.webstudio.web.admin.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.Test;

/**
 * The credentials an Active Directory connection is checked with.
 *
 * @author Yury Molchan
 */
class CredentialsTest {

    private static String encoded(String credentials) {
        return Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void takesEverythingAfterTheFirstColonAsThePassword() {
        var credentials = Credentials.decode(encoded("jsmith:pa:ss"));

        assertEquals("jsmith", credentials.getUsername());
        assertEquals("pa:ss", credentials.getPassword());
    }

    @Test
    void acceptsAnEmptyPassword() {
        var credentials = Credentials.decode(encoded("jsmith:"));

        assertEquals("jsmith", credentials.getUsername());
        assertEquals("", credentials.getPassword());
    }

    @Test
    void refusesCredentialsWithoutAColonAndDoesNotRepeatThem() {
        var value = encoded("jsmith-secret");

        var refused = assertThrows(IllegalArgumentException.class, () -> Credentials.decode(value));

        assertFalse(refused.getMessage().contains(value));
    }
}
