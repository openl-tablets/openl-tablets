package org.openl.rules.table.properties.model;

/**
 * The type of one value of a business dimension, as its {@code @type} setting spells it.
 *
 * @author Yury Molchan
 */
public enum ValueType {
    DATE,
    INTEGER,
    STRING,
    /** One code of the list of values of the dimension. */
    ENUM
}
