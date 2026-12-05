package org.openl.studio.projects.validator.file;

import java.nio.file.Path;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.validation.Errors;
import org.springframework.validation.Validator;

import org.openl.studio.projects.service.files.FileCriteriaQuery;
import org.openl.util.StringUtils;

/**
 * Validator for {@link FileCriteriaQuery}.
 * Validates query parameters for security and correctness.
 */
@Component
public class FileCriteriaQueryValidator implements Validator {

    private static final int MAX_NAME_PATTERN_LENGTH = 255;
    private static final int MAX_EXTENSION_LENGTH = 20;
    private static final String EXTENSIONS_FIELD = "extensions";

    @Override
    public boolean supports(Class<?> clazz) {
        return FileCriteriaQuery.class.isAssignableFrom(clazz);
    }

    @Override
    public void validate(Object target, Errors errors) {
        var query = (FileCriteriaQuery) target;

        validateBasePath(query.basePath(), errors);
        validateNamePattern(query.namePattern(), errors);
        validateExtensions(query.extensions(), errors);
        validateConflictingFilters(query, errors);
    }

    /**
     * Validates base path for path traversal attacks.
     */
    private void validateBasePath(String basePath, Errors errors) {
        if (StringUtils.isNotBlank(basePath) && !isSafeBasePath(basePath)) {
            errors.rejectValue("basePath", "file.base-path.invalid.message", new Object[]{basePath}, null);
        }
    }

    private static boolean isSafeBasePath(String basePath) {
        // Null byte injection and the obvious attacks
        if (basePath.contains("\0") || basePath.startsWith("/") || basePath.startsWith("\\")
                || basePath.contains("..")) {
            return false;
        }
        try {
            var normalized = Path.of(basePath).normalize();
            // A path that normalization changes is a traversal attempt
            return basePath.replace('\\', '/').equals(normalized.toString().replace('\\', '/'))
                    && !normalized.isAbsolute();
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private void validateNamePattern(String namePattern, Errors errors) {
        if (namePattern == null) {
            return;
        }

        if (namePattern.length() > MAX_NAME_PATTERN_LENGTH) {
            errors.rejectValue("namePattern", "file.name-pattern.too-long.message");
            return;
        }

        if (namePattern.contains("/") || namePattern.contains("\\")) {
            errors.rejectValue("namePattern", "file.name-pattern.invalid.message");
        }
    }

    static void validateExtensions(Set<String> extensions, Errors errors) {
        if (extensions == null) {
            return;
        }
        for (String ext : extensions) {
            if (ext == null || ext.length() > MAX_EXTENSION_LENGTH || !ext.matches("^[a-zA-Z0-9]+$")) {
                errors.rejectValue(EXTENSIONS_FIELD, "file.extension.invalid.message", new Object[]{ext}, null);
                return;
            }
        }
    }

    private void validateConflictingFilters(FileCriteriaQuery query, Errors errors) {
        if (query.foldersOnly() && !query.extensions().isEmpty()) {
            errors.rejectValue(EXTENSIONS_FIELD, "file.filters.conflict.message");
        }
    }
}
