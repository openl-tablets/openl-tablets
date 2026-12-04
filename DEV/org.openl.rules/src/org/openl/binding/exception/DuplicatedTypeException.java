package org.openl.binding.exception;

import java.io.Serial;

import org.openl.exception.OpenlNotCheckedException;

public class DuplicatedTypeException extends OpenlNotCheckedException {

    @Serial
    private static final long serialVersionUID = 1L;

    public DuplicatedTypeException(String type) {
        super("Type '%s' has already been defined.".formatted(type));
    }

}
