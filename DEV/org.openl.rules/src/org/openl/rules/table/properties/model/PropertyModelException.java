package org.openl.rules.table.properties.model;

import lombok.Getter;

/**
 * A mistake in the files of the business properties. The message names the file and, when there is one, the line.
 *
 * @author Yury Molchan
 */
@Getter
public class PropertyModelException extends RuntimeException {

    /** The name of the file in the folder that has the mistake. */
    private final String file;

    PropertyModelException(String file, int line, String message) {
        super("%s:%d: %s".formatted(file, line, message));
        this.file = file;
    }

    PropertyModelException(String file, String message) {
        super("%s: %s".formatted(file, message));
        this.file = file;
    }
}
