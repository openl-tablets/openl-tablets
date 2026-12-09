package org.openl.studio.settings.model.constraint;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import jakarta.validation.ConstraintValidatorContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class NewBranchNamePatternConstraintValidatorTest {

    private final NewBranchNamePatternConstraintValidator validator = new NewBranchNamePatternConstraintValidator();
    private ConstraintValidatorContext ctx;

    @BeforeEach
    void setUp() {
        ctx = mock(ConstraintValidatorContext.class, RETURNS_DEEP_STUBS);
    }

    @Test
    void acceptsPatternsOfOneCharacterAndWithPlaceholders() {
        assertTrue(validator.isValid("a", ctx));
        assertTrue(validator.isValid("{username}", ctx));
        assertTrue(validator.isValid("WebStudio/{project-name}/{username}/{current-date}", ctx));
        verify(ctx, never()).buildConstraintViolationWithTemplate(anyString());
    }

    @Test
    void reportsAnUnknownPlaceholderOnce() {
        assertFalse(validator.isValid("{branch}", ctx));
        verify(ctx, times(1)).buildConstraintViolationWithTemplate(anyString());
        verify(ctx).buildConstraintViolationWithTemplate(
                "Only the following placeholder options are available: {project-name}, {username}, {current-date}");
    }

    @Test
    void rejectsADotOrASlashAtAnEnd() {
        assertFalse(validator.isValid(".", ctx));
        assertFalse(validator.isValid("a/", ctx));
        assertFalse(validator.isValid("/a", ctx));
        verify(ctx, times(3)).buildConstraintViolationWithTemplate("Invalid branch name. Cannot start with '.' or '/'.");
    }
}
