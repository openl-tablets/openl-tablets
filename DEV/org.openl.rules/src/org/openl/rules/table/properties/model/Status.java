package org.openl.rules.table.properties.model;

/**
 * The state of a business dimension, as its {@code @status} setting spells it.
 *
 * @author Yury Molchan
 */
public enum Status {
    ACTIVE,
    /** A table that sets a property of the dimension gets a warning. */
    DEPRECATED,
    /** A table that sets a property of the dimension has an error, and the dimension is not dispatched by. */
    DISABLED
}
