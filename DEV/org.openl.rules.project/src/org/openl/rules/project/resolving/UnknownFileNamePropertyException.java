package org.openl.rules.project.resolving;

import java.io.Serial;

/**
 * A file name pattern names a property the definitions it is read by do not have.
 *
 * <p>The property may still be one a project the pattern's project depends on declares in its folder
 * {@code business-properties}: those are known only when the project is compiled.
 *
 * @author Yury Molchan
 */
public class UnknownFileNamePropertyException extends InvalidFileNamePatternException {

    @Serial
    private static final long serialVersionUID = 1L;

    public UnknownFileNamePropertyException(String property) {
        super("Found unsupported property '%s' in file name pattern.".formatted(property));
    }
}
