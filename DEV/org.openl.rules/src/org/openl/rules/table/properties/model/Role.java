package org.openl.rules.table.properties.model;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * What a table property holds for its dimension, and so how a table is compared with a call.
 *
 * @author Yury Molchan
 */
@Getter
@RequiredArgsConstructor
public enum Role {
    /** The start of a period or of a range: the table fits when it is before or equal to the value of the call. */
    FROM("le"),
    /** The end of a period or of a range: the table fits when it is after or equal to the value of the call. */
    TO("ge"),
    /** A list of values: the table fits when the list holds the value of the call. */
    IN("contains"),
    /** One value: the table fits when it equals the value of the call. */
    IS("eq"),
    /** One value that describes the table and is never compared with a call. */
    LABEL(null);

    /**
     * The operation of a dispatcher table that compares the table property with the attribute of the dimension, or
     * {@code null} for a property that is not compared.
     */
    private final @Nullable String operation;
}
