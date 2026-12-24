package org.openl.rules.openapi;

import java.io.Serial;

import org.jspecify.annotations.NullMarked;

/**
 * An OpenAPI file refers to something the server must not read for its author.
 *
 * <p>The message names the reference and the file that holds it. For a remote address it also names the setting
 * that allows the host.
 *
 * @author Yury Molchan
 */
@NullMarked
public class RefusedReferenceException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    RefusedReferenceException(String message) {
        super(message);
    }
}
