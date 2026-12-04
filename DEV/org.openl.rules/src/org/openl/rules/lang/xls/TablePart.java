package org.openl.rules.lang.xls;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

import org.openl.rules.table.IGridTable;

@RequiredArgsConstructor
@Getter
public class TablePart {

    @Setter
    String partName;
    @Setter
    int part;
    @Setter
    boolean vertical;
    @Setter
    int size;

    final IGridTable table;
    final XlsSheetSourceCodeModule source;

}
