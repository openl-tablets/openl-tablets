package org.openl.rules.excel.builder;

import org.apache.poi.ss.util.CellRangeAddress;

public record CellRangeSettings(int height, int width) {

    public CellRangeSettings(CellRangeAddress cellRangeAddress) {
        this(cellRangeAddress.getLastRow() - cellRangeAddress.getFirstRow(),
                cellRangeAddress.getLastColumn() - cellRangeAddress.getFirstColumn());
    }
}
