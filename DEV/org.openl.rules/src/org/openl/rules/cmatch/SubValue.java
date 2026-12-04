package org.openl.rules.cmatch;

import lombok.Getter;
import lombok.Setter;

import org.openl.rules.table.IGridRegion;
import org.openl.rules.table.ui.ICellStyle;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.source.impl.StringSourceCodeModule;

/**
 * A cell of a ColumnMatch table: its trimmed text, its indent and where it is.
 */
public class SubValue {
    @Getter
    private final String string;
    private final IOpenSourceCodeModule cell;
    @Getter
    private final int indent;
    @Getter
    @Setter
    private IGridRegion gridRegion;

    public SubValue(String string, IOpenSourceCodeModule cell, ICellStyle cellStyle) {
        this.string = string;
        this.cell = cell;
        indent = cellStyle == null ? 0 : cellStyle.getIndent();
    }

    /**
     * The trimmed text as a source to compile or to report an error at. It points to the cell.
     */
    public IOpenSourceCodeModule getSource() {
        return new StringSourceCodeModule(string, cell.getUri());
    }
}
