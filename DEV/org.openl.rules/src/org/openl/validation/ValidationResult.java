package org.openl.validation;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

import org.openl.message.OpenLMessage;

/**
 * The <code>ValidationResult</code> defines contract that used in validation process.
 * <p>
 * While OpenL engine base concept is rules sets the validation process used list of {@link OpenLMessage} as a container
 * to accumulate problems of each rule.
 */
public class ValidationResult {

    /**
     * Messages of validation process.
     */
    private Collection<OpenLMessage> messages;

    /**
     * Creates a validation result without messages.
     */
    public ValidationResult() {
    }

    public ValidationResult(Collection<OpenLMessage> messages) {
        if (messages == null) {
            this.messages = List.of();
        } else {
            this.messages = new LinkedHashSet<>(messages);
        }
    }

    /**
     * Gets validation messages.
     *
     * @return list of messages
     */
    public Collection<OpenLMessage> getMessages() {
        if (messages == null) {
            return List.of();
        }
        return Collections.unmodifiableCollection(messages);
    }
}
