package org.openl.binding.impl;

import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * A key of a record of a data table, written in a cell of a column that refers to that table.
 *
 * <p>The usage leads to the data table and names the cell that holds the key in the row of the record. The cell
 * itself holds a plain value, not an expression.
 */
@Getter
@Builder
@EqualsAndHashCode
public class DataKeyUsage implements NodeUsage {

    private final int start;

    /** The ending index, exclusive. */
    private final int end;

    private final String description;

    /** The location of the data table. */
    private final String uri;

    /** The address of the cell that holds the key in the data table, such as {@code B7}. */
    private final String cell;

    @Override
    public NodeType getNodeType() {
        return NodeType.DATA;
    }
}
