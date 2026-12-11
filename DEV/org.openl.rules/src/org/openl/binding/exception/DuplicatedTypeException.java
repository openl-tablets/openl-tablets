package org.openl.binding.exception;

import java.io.Serial;

import org.openl.exception.OpenlNotCheckedException;

public class DuplicatedTypeException extends OpenlNotCheckedException {

    @Serial
    private static final long serialVersionUID = 1L;

    public DuplicatedTypeException(String type) {
        super(messageOf(type));
    }

    /** The message about a type of the given name defined twice. */
    public static String messageOf(String type) {
        return "Type '%s' has already been defined.".formatted(type);
    }

}
