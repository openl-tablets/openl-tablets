package org.openl.studio.common.exception;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@RequiredArgsConstructor(access = AccessLevel.PROTECTED)
@ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
public class RestRuntimeException extends RuntimeException {

    private static final String DEF_ERROR_PREFIX = "openl.error.";

    private final String code;
    @Getter
    private final transient Object[] args;

    protected RestRuntimeException(String code) {
        this(code, null);
    }

    /**
     * The status of the response that answers this error, as the {@link ResponseStatus} of its class declares it.
     *
     * <p>Every error has one: this class declares {@code 500}, which a subclass overrides.
     */
    public @NonNull HttpStatus getHttpStatus() {
        return AnnotationUtils.findAnnotation(getClass(), ResponseStatus.class).code();
    }

    public String getErrorCode() {
        return DEF_ERROR_PREFIX + getHttpStatus().value() + "." + code;
    }

    /**
     * Records the failure this error answers for, so the server log tells why it happened.
     *
     * <p>The client is answered by the code of this error alone, whatever the failure is.
     *
     * @return this error, to be thrown
     */
    public RestRuntimeException causedBy(Throwable cause) {
        initCause(cause);
        return this;
    }

}
