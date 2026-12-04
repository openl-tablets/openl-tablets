/*
 * Created on Jun 3, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.binding.exception;

import java.io.Serial;

import org.openl.exception.OpenlNotCheckedException;

/**
 * @author snshor
 */
public class DuplicatedVarException extends OpenlNotCheckedException {

    @Serial
    private static final long serialVersionUID = 1L;

    public DuplicatedVarException(String variableName) {
        super("Variable '%s' is already defined.".formatted(variableName));
    }

}
