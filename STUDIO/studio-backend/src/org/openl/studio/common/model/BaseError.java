package org.openl.studio.common.model;

import io.swagger.v3.oas.annotations.Parameter;
import lombok.Setter;
import lombok.experimental.Accessors;

import org.openl.studio.common.ApiExceptionControllerAdvice;

/**
 * Base Error model for handling Exceptions in OpenL Studio REST API
 *
 * @author Vladyslav Pikus
 * @see ApiExceptionControllerAdvice
 */
public class BaseError {

    @Parameter(description = "Error code")
    public final String code;

    @Parameter(description = "Localized error message")
    public final String message;

    protected BaseError(Builder from) {
        this.code = from.code;
        this.message = from.message;
    }

    public static Builder builder() {
        return new Builder();
    }

    @Setter
    @Accessors(fluent = true)
    public static class Builder {
        private String code;
        private String message;

        protected Builder() {
        }

        public BaseError build() {
            return new BaseError(this);
        }
    }

}
