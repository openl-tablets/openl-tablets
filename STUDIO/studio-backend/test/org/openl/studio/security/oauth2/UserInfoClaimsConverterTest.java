package org.openl.studio.security.oauth2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/**
 * The user of OpenL Studio built from the claims of an OAuth2 user info.
 *
 * @author Yury Molchan
 */
class UserInfoClaimsConverterTest {

    private final UserInfoClaimsConverter converter = new UserInfoClaimsConverter(new MockEnvironment()
            .withProperty("security.oauth2.attribute.username", "preferred_username")
            .withProperty("security.oauth2.attribute.first-name", "given_name")
            .withProperty("security.oauth2.attribute.email", "email")
            .withProperty("security.oauth2.attribute.groups", "groups"), user -> {
            }, (username, authorities) -> new ArrayList<>(authorities));

    @Test
    void aListClaimGivesItsFirstElement() {
        var user = converter.convert(Map.of("preferred_username", "jdoe",
                "email", List.of("jdoe@example.com", "john@example.com"),
                "given_name", List.of(),
                "groups", List.of("Analysts")));

        assertEquals("jdoe", user.getUsername());
        assertEquals("jdoe@example.com", user.getEmail());
        assertNull(user.getFirstName());
        assertEquals("Analysts", user.getAuthorities().iterator().next().getAuthority());
    }
}
