package org.openl.studio.security;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.openl.rules.security.SimpleUser;
import org.openl.rules.security.UserExternalFlags;
import org.openl.rules.security.UserExternalFlags.Feature;
import org.openl.rules.webstudio.service.UserManagementService;
import org.openl.studio.common.exception.ConflictException;

class ProfileCompletenessTest {

    private static final String INCOMPLETE = "openl.error.409.profile.incomplete.message";
    private static final String CONTROLLED_EXTERNALLY = "openl.error.409.profile.incomplete.external.message";

    private final UserManagementService users = mock(UserManagementService.class);
    private final ProfileCompleteness completeness = new ProfileCompleteness(users);

    private void stored(@Nullable String email, @Nullable String displayName, Feature... external) {
        var flags = UserExternalFlags.builder();
        for (var feature : external) {
            flags.applyFeature(feature, true);
        }
        when(users.getUserDetails("jdoe")).thenReturn(SimpleUser.builder()
                .setUsername("jdoe")
                .setEmail(email)
                .setDisplayName(displayName)
                .setExternalFlags(flags.build())
                .build());
    }

    private void assertRefused(String code, String emptyFields) {
        assertFalse(completeness.isComplete("jdoe"));
        var refusal = assertThrows(ConflictException.class, () -> completeness.requireComplete("jdoe"));
        assertEquals(code, refusal.getErrorCode());
        assertArrayEquals(new Object[]{emptyFields}, refusal.getArgs());
    }

    @Test
    void letsAUserWithAnEmailAndADisplayNameWork() {
        stored("jdoe@example.com", "John Doe");

        assertTrue(completeness.isComplete("jdoe"));
        assertDoesNotThrow(() -> completeness.requireComplete("jdoe"));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "null, null, no email and no display name",
            "'', ' ', no email and no display name",
            "null, John Doe, no email",
            "jdoe@example.com, ' ', no display name"
    })
    void namesTheEmptyFields(@Nullable String email, @Nullable String displayName, String emptyFields) {
        stored(email, displayName);

        assertRefused(INCOMPLETE, emptyFields);
    }

    @Test
    void refusesAUserWhoIsNotStored() {
        assertRefused(INCOMPLETE, "no email and no display name");
    }

    @Test
    void tellsThatAnExternalSystemControlsAnEmptyField() {
        stored("", "John Doe", Feature.EXTERNAL_EMAIL);
        assertRefused(CONTROLLED_EXTERNALLY, "no email");

        stored("jdoe@example.com", null, Feature.EXTERNAL_DISPLAY_NAME);
        assertRefused(CONTROLLED_EXTERNALLY, "no display name");
    }

    /** The user enters the empty field, whatever controls the other one. */
    @Test
    void leavesAnExternalFieldWithAValueOutOfTheReason() {
        stored("jdoe@example.com", null, Feature.EXTERNAL_EMAIL);
        assertRefused(INCOMPLETE, "no display name");

        stored(null, "John Doe", Feature.EXTERNAL_DISPLAY_NAME);
        assertRefused(INCOMPLETE, "no email");
    }
}
