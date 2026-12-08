package org.openl.syntax.exception;

import java.util.ArrayList;
import java.util.Collection;

import lombok.Getter;

import org.openl.message.OpenLMessage;

/**
 * Handles all errors during compiling OpenL rules. Added possibility to handle list of {@link OpenLMessage}.
 */
public class CompositeOpenlException extends RuntimeException {

    private static final String SEPARATOR = "-".repeat(85);

    /**
     * Syntax errors.
     */
    @Getter
    private final SyntaxNodeException[] errors;
    private final transient Collection<OpenLMessage> errorMessages;

    public CompositeOpenlException(String message,
                                   SyntaxNodeException[] errors,
                                   Collection<OpenLMessage> errorMessages) {
        super(message);
        this.errors = errors != null ? errors : SyntaxNodeException.EMPTY_ARRAY;
        this.errorMessages = errorMessages != null ? new ArrayList<>(errorMessages) : new ArrayList<>();
    }

    @Override
    public String getMessage() {
        var text = new StringBuilder();
        var message = super.getMessage();
        if (message != null) {
            text.append(message).append("\r\n");
        }
        for (SyntaxNodeException error : errors) {
            text.append(error).append("\r\n");
        }
        text.append("+++There are ").append(errorMessages.size()).append(" exceptions\r\n");
        for (OpenLMessage errorMessage : errorMessages) {
            text.append(errorMessage).append("\r\n").append(SEPARATOR).append("\r\n");
        }
        return text.toString();
    }

    public OpenLMessage[] getErrorMessages() {
        return errorMessages.toArray(OpenLMessage[]::new);
    }
}
