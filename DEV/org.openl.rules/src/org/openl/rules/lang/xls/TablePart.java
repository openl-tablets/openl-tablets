package org.openl.rules.lang.xls;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

import org.openl.rules.table.IGridTable;

@Setter
@RequiredArgsConstructor
@Getter
public class TablePart {

    String partName;
    int part;
    boolean vertical;
    int size;

    final IGridTable table;
    final XlsSheetSourceCodeModule source;

}
