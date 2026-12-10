package org.openl.rules.rest.validation;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.eclipse.jgit.errors.CorruptObjectException;
import org.eclipse.jgit.util.SystemReader;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;

import org.openl.rules.webstudio.util.NameChecker;
import org.openl.util.OS;
import org.openl.util.StringUtils;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class PathConstraintValidator implements ConstraintValidator<PathConstraint, String> {

    /**
     * An absolute Windows path: a drive letter, a colon and either kind of slash, such as {@code C:\openl}.
     */
    private static final Pattern WINDOWS_ABSOLUTE_PATH = Pattern.compile("^[A-Za-z]:[\\\\/]");

    /** Whether the server runs on Windows, where such a path names a folder of its own. */
    private final boolean windows;

    private boolean allowTrailingSlash;
    private boolean allowLeadingSlash;
    private Set<String> allowedSchemes;

    public PathConstraintValidator() {
        this(OS.isWindows());
    }

    @Override
    public void initialize(PathConstraint constraintAnnotation) {
        allowTrailingSlash = constraintAnnotation.allowTrailingSlash();
        allowLeadingSlash = constraintAnnotation.allowLeadingSlash();
        allowedSchemes = Arrays.stream(constraintAnnotation.allowedSchemes())
                .map(s -> s.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
    }

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        context.disableDefaultConstraintViolation();
        if (StringUtils.isEmpty(value)) {
            return true;
        }
        if (!allowedSchemes.isEmpty()) {
            if (WINDOWS_ABSOLUTE_PATH.matcher(value).find()) {
                return isValidWindowsPath(value, context);
            }
            try {
                var uri = new URI(value);
                //If scheme is null, we validate it as a local path
                if (uri.getScheme() != null) {
                    if (allowedSchemes.contains(uri.getScheme().toLowerCase(Locale.ROOT))) {
                        return true;
                    }
                    String listOfAllowedSchemes = String.join(", ", allowedSchemes);

                    context.unwrap(HibernateConstraintValidatorContext.class)
                            .addMessageParameter("scheme", uri.getScheme())
                            .addMessageParameter("allowedSchemes", listOfAllowedSchemes)
                            .buildConstraintViolationWithTemplate("{openl.constraints.path.incorrect.scheme.message}")
                            .addConstraintViolation();

                    return false;
                }
            } catch (URISyntaxException e) {
                //do nothing, check it as a path
            }
        }
        //Checking path
        return isValidPath(value, context);
    }

    /**
     * Checks a local path written the Windows way. Its drive letter is not a URL scheme, and its folders are checked
     * as the folders of any other path. A server on another system has no drives, and would read the path as a
     * folder named after the whole of it, so there it is refused.
     */
    private boolean isValidWindowsPath(String value, ConstraintValidatorContext context) {
        if (!windows) {
            context.buildConstraintViolationWithTemplate("{openl.constraints.path.windows.message}")
                    .addConstraintViolation();
            return false;
        }
        return isValidPath(value.substring(2).replace('\\', '/'), context);
    }

    private boolean isValidPath(String value, ConstraintValidatorContext context) {
        var basicCheck = true;
        if (!allowLeadingSlash && value.startsWith("/")) {
            context.buildConstraintViolationWithTemplate("{openl.constraints.path.1.message}").addConstraintViolation();
            basicCheck = false;
        }
        if (!allowTrailingSlash && value.endsWith("/")) {
            context.buildConstraintViolationWithTemplate("{openl.constraints.path.2.message}").addConstraintViolation();
            basicCheck = false;
        }
        if (!basicCheck) {
            return false;
        }
        try {
            // Cross-platform path check
            NameChecker.validatePath(value);
        } catch (IOException | IllegalArgumentException e) {
            addViolation(context, e.getMessage());
            return false;
        }
        return allowLeadingSlash || isValidInRepository(value, context);
    }

    /**
     * Checks a path inside a repository against the names Git refuses, such as a {@code .git} folder. A path that
     * may start with a slash names a location of the server instead, which Git does not restrict.
     */
    private static boolean isValidInRepository(String value, ConstraintValidatorContext context) {
        try {
            var folder = value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
            SystemReader.getInstance().checkPath(folder);
            return true;
        } catch (CorruptObjectException e) {
            addViolation(context, StringUtils.capitalize(e.getMessage()));
            return false;
        }
    }

    /** Reports the message as written: it quotes the path, whose braces and backslashes are no message template. */
    private static void addViolation(ConstraintValidatorContext context, String message) {
        context.unwrap(HibernateConstraintValidatorContext.class)
                .addMessageParameter("error", message)
                .buildConstraintViolationWithTemplate("{error}")
                .addConstraintViolation();
    }
}
