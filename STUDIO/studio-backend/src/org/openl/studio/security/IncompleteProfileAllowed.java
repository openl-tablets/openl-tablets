package org.openl.studio.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks an endpoint, or every endpoint of a controller, that stays available to a user whose profile has no email or
 * no display name.
 *
 * <p>Mark only what the user needs to complete the profile: the own profile, the verification of the email, and the
 * general information the pages read. {@link CompleteProfileInterceptor} refuses every other request of such a user.
 */
@Documented
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface IncompleteProfileAllowed {
}
