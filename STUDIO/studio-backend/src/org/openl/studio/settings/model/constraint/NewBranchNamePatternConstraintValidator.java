package org.openl.studio.settings.model.constraint;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import org.openl.util.StringUtils;

public class NewBranchNamePatternConstraintValidator implements ConstraintValidator<NewBranchNamePatternConstraint, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext ctx) {
        if (StringUtils.isBlank(value)) {
            return true;
        }
        ctx.disableDefaultConstraintViolation();
        var newBranchName = value.replace("{project-name}", "project-name")
                .replace("{username}", "username")
                .replace("{current-date}", "current-date");
        if (newBranchName.contains("{") || newBranchName.contains("}")) {
            ctx.buildConstraintViolationWithTemplate("{openl.constraints.new-branch-pattern.placeholders.message}")
                    .addConstraintViolation();
            return false;
        }
        if (!newBranchName.matches("[^\\\\:*?\"<>|{}~^\\s]*")) {
            ctx.buildConstraintViolationWithTemplate("{openl.error.branch.name.invalid.message}")
                    .addConstraintViolation();
            return false;
        }
        if (newBranchName.contains("..") || newBranchName.contains("//")) {
            ctx.buildConstraintViolationWithTemplate("{openl.error.branch.name.invalid.1.message}")
                    .addConstraintViolation();
            return false;
        }
        if (!newBranchName.matches("[^./](.*[^./])?")) {
            ctx.buildConstraintViolationWithTemplate("{openl.error.branch.name.invalid.2.message}")
                    .addConstraintViolation();
            return false;
        }
        if (newBranchName.contains(".lock/") || newBranchName.endsWith(".lock")) {
            ctx.buildConstraintViolationWithTemplate("{openl.error.branch.name.invalid.3.message}")
                    .addConstraintViolation();
            return false;
        }
        return true;
    }
}
