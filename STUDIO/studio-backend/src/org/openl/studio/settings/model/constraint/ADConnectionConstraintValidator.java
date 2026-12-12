package org.openl.studio.settings.model.constraint;

import javax.naming.directory.InvalidSearchFilterException;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.ldap.authentication.ad.ActiveDirectoryLdapAuthenticationProvider;

import org.openl.rules.webstudio.web.admin.security.ADAuthenticationSettings;

public class ADConnectionConstraintValidator implements ConstraintValidator<ADConnectionConstraint, ADAuthenticationSettings> {

    @Override
    public boolean isValid(ADAuthenticationSettings settings, ConstraintValidatorContext ctx) {
        var creds = settings.getCredentials();
        if (creds == null) {
            // Skip validation if credentials are missing
            return true;
        }
        try {
            var ldapAuthenticationProvider = new ActiveDirectoryLdapAuthenticationProvider(
                    settings.getDomain(),
                    settings.getServerUrl());
            ldapAuthenticationProvider.setSearchFilter(settings.getSearchFilter());

            var authenticationToken = new UsernamePasswordAuthenticationToken(
                    creds.getUsername(),
                    creds.getPassword());
            ldapAuthenticationProvider.authenticate(authenticationToken);
            return true;
        } catch (AuthenticationException e) {
            if (e.getCause() instanceof InvalidSearchFilterException cause) {
                var message = "Invalid search filter: " + cause.getMessage();
                ViolationMessages.literal(ctx, message)
                        .addPropertyNode("searchFilter")
                        .addConstraintViolation();
            } else {
                ViolationMessages.literal(ctx, e.getMessage())
                        .addConstraintViolation();
            }
        } catch (RuntimeException e) {
            ViolationMessages.literal(ctx, extractRootMessage(e))
                    .addConstraintViolation();
        }
        return false;
    }

    private String extractRootMessage(Throwable t) {
        var root = t;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        return root.getMessage() != null ? root.getMessage() : t.toString();
    }
}
