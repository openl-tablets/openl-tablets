package org.openl.rules.table.properties.model;

/**
 * What a table property holds for its dimension, and so how a table is compared with a call.
 *
 * @author Yury Molchan
 */
public enum Role {
    /** The start of a period or of a range: the table fits when it is before or equal to the value of the call. */
    FROM,
    /** The end of a period or of a range: the table fits when it is after or equal to the value of the call. */
    TO,
    /** A list of values: the table fits when the list holds the value of the call. */
    IN,
    /** One value: the table fits when it equals the value of the call. */
    IS,
    /** One value that describes the table and is never compared with a call. */
    LABEL
}
