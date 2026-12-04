package org.openl.rules.table.properties.model;

/**
 * A mistake in the files of the business properties. The message names the file and, when there is one, the line.
 *
 * @author Yury Molchan
 */
public class PropertyModelException extends RuntimeException {

    PropertyModelException(String file, int line, String message) {
        super("%s:%d: %s".formatted(file, line, message));
    }

    PropertyModelException(String file, String message) {
        super("%s: %s".formatted(file, message));
    }
}
