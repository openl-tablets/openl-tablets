package org.openl.rules.table;


import lombok.Getter;
import lombok.experimental.Delegate;


public class CompositeCell implements ICell {

    @Getter
    private final int column;
    @Getter
    private final int row;
    @Getter
    private final IGridRegion region;
    @Delegate
    private final ICell delegate;
    private final IGridTable gridTable;

    /**
     * parameters column and row are different from inner column and row in cell delegate.
     */
    public CompositeCell(int column, int row, IGridRegion region, ICell delegate, IGridTable gridTable) {
        this.column = column;
        this.row = row;
        this.region = region;
        this.delegate = delegate;
        this.gridTable = gridTable;
    }

    @Override
    public IGridRegion getAbsoluteRegion() {
        // the region of the sheet the cell covers: the merge it belongs to, as the cell of the sheet tells it
        return delegate.getAbsoluteRegion();
    }

    /**
     * The height of the cell in this grid. A merged region of this grid is laid out as this grid shows it already;
     * a cell of the sheet of a transposed table is as high as it is wide on its sheet.
     */
    @Override
    public int getHeight() {
        if (region != null) {
            return GridRegionUtils.height(region);
        }
        return gridTable.isNormalOrientation() ? delegate.getHeight() : delegate.getWidth();
    }

    /**
     * The width of the cell in this grid. A merged region of this grid is laid out as this grid shows it already;
     * a cell of the sheet of a transposed table is as wide as it is high on its sheet.
     */
    @Override
    public int getWidth() {
        if (region != null) {
            return GridRegionUtils.width(region);
        }
        return gridTable.isNormalOrientation() ? delegate.getWidth() : delegate.getHeight();
    }

}
