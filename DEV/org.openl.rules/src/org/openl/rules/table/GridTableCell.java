package org.openl.rules.table;


import lombok.Getter;
import lombok.experimental.Delegate;


class GridTableCell implements ICell {

    @Getter
    private final int column;
    @Getter
    private final int row;
    private final IGridTable table;
    @Delegate
    private final ICell cell;

    public GridTableCell(int column, int row, IGridTable table) {
        this.column = column;
        this.row = row;
        this.table = table;
        var gridColumn = table.getGridColumn(column, row);
        var gridRow = table.getGridRow(column, row);
        this.cell = table.getGrid().getCell(gridColumn, gridRow);
    }

    @Override
    public int getHeight() {
        return table.isNormalOrientation() ? cell.getHeight() : cell.getWidth();
    }

    @Override
    public int getWidth() {
        return table.isNormalOrientation() ? cell.getWidth() : cell.getHeight();
    }

}
