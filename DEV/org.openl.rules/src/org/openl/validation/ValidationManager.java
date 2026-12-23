package org.openl.validation;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.apache.commons.lang3.exception.ExceptionUtils;

import org.openl.ICompileContext;
import org.openl.binding.IBindingContext;
import org.openl.message.OpenLMessagesUtils;
import org.openl.types.IOpenClass;

public final class ValidationManager {

    private ValidationManager() {
        // Utility class
    }

    private static final ThreadLocal<Boolean> validationEnabled = new ThreadLocal<>(); // Workaround

    public static boolean isValidationEnabled() {
        var validationIsOn = validationEnabled.get();
        return validationIsOn == null || validationIsOn;
    }

    public static void turnOffValidation() {
        validationEnabled.set(Boolean.FALSE);
    }

    public static void turnOnValidation() {
        validationEnabled.remove();
    }

    public static void validate(ICompileContext context, IOpenClass openClass, IBindingContext bindingContext) {
        var validationResults = processValidation(context, openClass);
        for (ValidationResult validationResult : validationResults) {
            bindingContext.addMessages(validationResult.getMessages());
        }
    }

    /**
     * Invokes validation process for each registered validator.
     *
     * @param openClass openClass to validate
     * @return list of validation results
     */
    public static List<ValidationResult> processValidation(ICompileContext context, IOpenClass openClass) {
        if (!ValidationManager.isValidationEnabled()) {
            return List.of();
        }
        var results = new ArrayList<ValidationResult>();
        // Check that compile context initialized. If context is null or
        // validation switched off then skip validation process.
        if (context != null) {
            Set<IOpenLValidator> validators = context.getValidators();
            for (IOpenLValidator validator : validators) {
                ValidationResult result;
                try {
                    result = validator.validate(openClass);
                } catch (Exception e) {
                    result = failureOf(validator, e);
                }
                results.add(result);
            }
        }
        return results;
    }

    /**
     * The result of a validator that failed with an exception: one error message that names the validator and the
     * root cause of the failure.
     *
     * @param validator the validator that failed
     * @param failure   the exception it threw
     * @return the result with the error message
     */
    public static ValidationResult failureOf(IOpenLValidator validator, Exception failure) {
        return new ValidationResult(
                List.of(
                        OpenLMessagesUtils.newErrorMessage("Failed to execute validator: %s. %s".formatted(
                                validator.getClass().getTypeName(),
                                ExceptionUtils.getRootCauseMessage(failure)))));
    }

}
