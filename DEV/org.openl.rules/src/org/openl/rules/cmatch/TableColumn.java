package org.openl.rules.cmatch;

import lombok.Getter;

@Getter
public class TableColumn {
    private final String id;
    private final int columnIndex;

    public TableColumn(String id, int columnIndex) {
        this.columnIndex = columnIndex;
        this.id = id;
    }
}
