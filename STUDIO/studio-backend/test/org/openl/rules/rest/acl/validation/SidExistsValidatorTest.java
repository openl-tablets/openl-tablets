package org.openl.rules.rest.acl.validation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.validation.ConstraintValidatorContext;

import org.junit.jupiter.api.Test;
import org.springframework.security.acls.domain.GrantedAuthoritySid;
import org.springframework.security.acls.domain.PrincipalSid;
import org.springframework.security.acls.model.Sid;

import org.openl.rules.webstudio.service.GroupManagementService;
import org.openl.rules.webstudio.service.UserManagementService;

/**
 * An access list entry names a user or a group that exists.
 */
class SidExistsValidatorTest {

    private final UserManagementService users = mock(UserManagementService.class);
    private final GroupManagementService groups = mock(GroupManagementService.class);
    private final SidExistsValidator validator = new SidExistsValidator(users, groups);
    private final ConstraintValidatorContext ctx = mock(ConstraintValidatorContext.class, RETURNS_DEEP_STUBS);

    @Test
    void acceptsAUserOrAGroupThatExists() {
        when(users.existsByName("jdoe")).thenReturn(true);
        when(groups.existsByName("Testers")).thenReturn(true);

        assertTrue(validator.isValid(new PrincipalSid("jdoe"), ctx));
        assertTrue(validator.isValid(new GrantedAuthoritySid("Testers"), ctx));
        verifyNoInteractions(ctx);
    }

    @Test
    void refusesAUserThatDoesNotExist() {
        assertFalse(validator.isValid(new PrincipalSid("ghost"), ctx));

        verify(ctx).disableDefaultConstraintViolation();
        verify(ctx).buildConstraintViolationWithTemplate("{openl.constraints.principal-sid.not.exists.message}");
        verifyNoInteractions(groups);
    }

    @Test
    void refusesAGroupThatDoesNotExist() {
        // A user of the same name is no group
        when(users.existsByName("jdoe")).thenReturn(true);

        assertFalse(validator.isValid(new GrantedAuthoritySid("jdoe"), ctx));

        verify(ctx).buildConstraintViolationWithTemplate(
                "{openl.constraints.granted-authority-sid.not.exists.message}");
    }

    @Test
    void leavesNoEntryToTheOtherChecks() {
        assertTrue(validator.isValid(null, ctx));
    }

    @Test
    void refusesAnEntryOfAnotherKind() {
        Sid other = mock(Sid.class);

        assertThrows(IllegalStateException.class, () -> validator.isValid(other, ctx));
    }
}
