package org.openl.rules.project.resolving;

import java.io.Serial;

/**
 * The descriptor of a project is missing or is not a valid descriptor, such as one deleted or still being written by
 * another program.
 *
 * <p>The message names the file and the reason, so it tells the failure without the stack trace.
 */
public class InvalidProjectDescriptorException extends ProjectResolvingException {

    @Serial
    private static final long serialVersionUID = 1L;

    public InvalidProjectDescriptorException(String message, Throwable cause) {
        super(message, cause);
    }
}
