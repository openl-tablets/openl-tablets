package org.openl.studio.projects.validator;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.regex.PatternSyntaxException;
import javax.annotation.ParametersAreNonnullByDefault;
import jakarta.annotation.Nullable;

import org.springframework.validation.Errors;
import org.springframework.validation.Validator;

import org.openl.rules.repository.api.BranchRepository;
import org.openl.util.StringUtils;

/**
 * Validator for new branch name.
 *
 * @author Vladyslav Pikus
 */
@ParametersAreNonnullByDefault
public class NewBranchValidator implements Validator {

    private final BranchRepository repository;
    private final String customRegex;
    private final String customRegexError;

    public NewBranchValidator(BranchRepository repository,
                              @Nullable String customRegex,
                              @Nullable String customRegexError) {
        this.repository = repository;
        this.customRegex = customRegex;
        this.customRegexError = customRegexError;
    }

    @Override
    public boolean supports(Class<?> clazz) {
        return clazz == String.class;
    }

    @Override
    public void validate(@Nullable Object target, Errors errors) {
        var newBranchName = (String) target;
        if (basicValidation(newBranchName, errors) && validateWithCustomPattern(newBranchName, errors)) {
            validateWithRepository(newBranchName, errors);
        }
    }

    private void validateWithRepository(String newBranchName, Errors errors) {
        if (!repository.isValidBranchName(newBranchName)) {
            errors.reject("branch.name.invalid.4.message");
            return;
        }
        try {
            for (String branch : repository.listBranches()) {
                if (branch.equalsIgnoreCase(newBranchName)) {
                    errors.reject("branch.name.exists.message", new Object[]{newBranchName}, null);
                    return;
                } else if (isFolderOf(branch, newBranchName)) {
                    errors.reject("branch.name.exists.1.message", new Object[]{newBranchName, branch}, null);
                    return;
                } else if (isFolderOf(newBranchName, branch)) {
                    errors.reject("branch.name.exists.2.message", new Object[]{newBranchName, branch}, null);
                    return;
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Whether the branch named first is a folder of the other one, ignoring the letter case as the existing branch check
     * does.
     */
    private static boolean isFolderOf(String folder, String branch) {
        return branch.length() > folder.length() && branch.charAt(folder.length()) == '/'
                && branch.regionMatches(true, 0, folder, 0, folder.length());
    }

    private boolean validateWithCustomPattern(String newBranchName, Errors errors) {
        if (StringUtils.isBlank(customRegex)) {
            // just skip it
            return true;
        }
        try {
            if (!newBranchName.matches(customRegex)) {
                if (StringUtils.isBlank(customRegexError)) {
                    errors.reject("branch.name.invalid.pattern.message", new Object[]{customRegex}, null);
                } else {
                    errors.reject(customRegexError, customRegexError);
                }
                return false;
            }
        } catch (PatternSyntaxException e) {
            errors.reject("branch.pattern.invalid.message");
            return false;
        }
        return true;
    }

    private boolean basicValidation(@Nullable String newBranchName, Errors errors) {
        if (StringUtils.isBlank(newBranchName)) {
            errors.reject("branch.name.empty.message");
            return false;
        }
        if (!newBranchName.matches("[^\\\\:*?\"<>|{}~^\\s]*")) {
            errors.reject("branch.name.invalid.message");
            return false;
        }
        if (newBranchName.contains(".lock/") || newBranchName.endsWith(".lock")) {
            errors.reject("branch.name.invalid.3.message");
            return false;
        }
        if (!newBranchName.matches("[^./](.*[^./])?")) {
            errors.reject("branch.name.invalid.2.message");
            return false;
        }
        if (!newBranchName.matches("(.(?<![./]{2}))+")) {
            errors.reject("branch.name.invalid.1.message");
            return false;
        }
        return true;
    }
}
