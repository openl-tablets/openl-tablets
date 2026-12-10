package org.openl.rules.rest.validation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.validation.ConstraintValidatorContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import org.openl.rules.rest.model.ChangePasswordModel;
import org.openl.rules.security.User;
import org.openl.rules.webstudio.service.UserManagementService;
import org.openl.studio.security.CurrentUserInfo;

class ChangePasswordConstraintValidatorTest {

    private final UserManagementService users = mock(UserManagementService.class);
    private final CurrentUserInfo currentUser = mock(CurrentUserInfo.class);
    private final ConstraintValidatorContext context = mock(ConstraintValidatorContext.class, RETURNS_DEEP_STUBS);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final ChangePasswordConstraintValidator validator = new ChangePasswordConstraintValidator(users,
            encoder,
            currentUser);

    @BeforeEach
    void setUp() {
        var user = mock(User.class);
        when(user.getPassword()).thenReturn("old-secret");
        when(currentUser.getUserName()).thenReturn("jdoe");
        when(users.getUser("jdoe")).thenReturn(user);
        when(encoder.matches("old-secret", "old-secret")).thenReturn(true);
    }

    @Test
    void acceptsAProfileWithoutAPasswordChange() {
        assertTrue(validator.isValid(null, context));
        assertTrue(validator.isValid(new ChangePasswordModel(), context));
        verifyNoInteractions(users);
    }

    @Test
    void acceptsANewPasswordConfirmedWithTheCurrentOne() {
        var change = change("old-secret", "new-secret", "new-secret");

        assertTrue(validator.isValid(change, context));
        verify(context, never()).buildConstraintViolationWithTemplate(anyString());
    }

    @Test
    void requiresTheCurrentPassword() {
        assertRefused(change(null, "new-secret", "new-secret"), "{openl.constraints.password.empty.message}");
        assertRefused(change("", "new-secret", "new-secret"), "{openl.constraints.password.empty.message}");
    }

    @Test
    void refusesABlankNewPassword() {
        assertRefused(change("old-secret", null, null), "{openl.constraints.password.empty-new.message}");
        assertRefused(change("old-secret", "   ", "   "), "{openl.constraints.password.empty-new.message}");
    }

    @Test
    void refusesAnUnconfirmedNewPassword() {
        assertRefused(change("old-secret", "new-secret", "new-secreT"),
                "{openl.constraints.password.not-match.message}");
        assertRefused(change("old-secret", "new-secret", null), "{openl.constraints.password.not-match.message}");
    }

    @Test
    void refusesAWrongCurrentPassword() {
        assertRefused(change("guess", "new-secret", "new-secret"),
                "{openl.constraints.password.wrong-current.message}");
    }

    private void assertRefused(ChangePasswordModel change, String message) {
        assertFalse(validator.isValid(change, context));
        verify(context).buildConstraintViolationWithTemplate(message);
        clearInvocations(context);
    }

    private static ChangePasswordModel change(String current, String newPassword, String confirm) {
        return new ChangePasswordModel().setCurrentPassword(current)
                .setNewPassword(newPassword)
                .setConfirmPassword(confirm);
    }
}
