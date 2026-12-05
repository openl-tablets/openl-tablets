package org.openl.rules.table.properties.model;

import java.util.Date;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * The type of one value of a business dimension, as its {@code @type} setting spells it.
 *
 * @author Yury Molchan
 */
@Getter
@RequiredArgsConstructor
public enum ValueType {
    DATE(Date.class),
    INTEGER(Integer.class),
    STRING(String.class),
    /** One code of the list of values of the dimension. */
    ENUM(String.class);

    /** The Java class of one value. */
    private final Class<?> javaType;
}
