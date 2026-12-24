package org.openl.studio.settings.model.constraint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Validation;

import org.hibernate.validator.messageinterpolation.ParameterMessageInterpolator;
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
        verify(ctx).buildConstraintViolationWithTemplate("{openl.constraints.new-branch-pattern.placeholders.message}");
    }

    @Test
    void rejectsADotOrASlashAtAnEnd() {
        assertFalse(validator.isValid(".", ctx));
        assertFalse(validator.isValid("a/", ctx));
        assertFalse(validator.isValid("/a", ctx));
        verify(ctx, times(3)).buildConstraintViolationWithTemplate("{openl.error.branch.name.invalid.2.message}");
    }

    @Test
    void tellsEachRuleInItsOwnWords() {
        assertEquals("Only the following placeholder options are available: {project-name}, {username}, {current-date}",
                messageOf("{branch}"));
        assertEquals("Invalid branch name. Must not contain whitespaces or following characters: "
                + "\\ : * ? \" < > | { } ~ ^", messageOf("a b"));
        assertEquals("Invalid branch name. Should not contain consecutive symbols '.' or '/'.", messageOf("a..b"));
        assertEquals("Invalid branch name. Cannot start with '.' or '/'.", messageOf("/a"));
        assertEquals("Invalid branch name. Should not contain '.lock/' or end with '.lock'.", messageOf("a.lock"));
    }

    /** The message a pattern is refused with, as the validation of a request words it. */
    private static String messageOf(String pattern) {
        try (var factory = Validation.byDefaultProvider()
                .configure()
                .messageInterpolator(new ParameterMessageInterpolator())
                .buildValidatorFactory()) {
            var violations = factory.getValidator().validate(new Settings(pattern));
            assertEquals(1, violations.size());
            return violations.iterator().next().getMessage();
        }
    }

    private record Settings(@NewBranchNamePatternConstraint String pattern) {
    }
}
