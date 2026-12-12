package org.openl.studio.settings.model.constraint;

import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.ConstraintValidatorContext.ConstraintViolationBuilder;

import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;

/**
 * Builds a violation whose message is shown as written.
 *
 * <p>The message of a database driver or an LDAP server is no message template: its braces, dollar signs and
 * backslashes stay as they are.
 *
 * @author Yury Molchan
 */
final class ViolationMessages {

    private ViolationMessages() {
    }

    /** Replaces the default violation with one that shows the given message as written. */
    static ConstraintViolationBuilder literal(ConstraintValidatorContext ctx, String message) {
        ctx.disableDefaultConstraintViolation();
        return ctx.unwrap(HibernateConstraintValidatorContext.class)
                .addMessageParameter("error", message)
                .buildConstraintViolationWithTemplate("{error}");
    }
}
