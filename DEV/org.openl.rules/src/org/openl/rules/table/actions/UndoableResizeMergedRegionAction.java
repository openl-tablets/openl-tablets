package org.openl.rules.table.actions;

import org.jspecify.annotations.Nullable;

import org.openl.rules.table.GridRegion;
import org.openl.rules.table.GridRegionUtils;
import org.openl.rules.table.IGridRegion;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.IWritableGrid;

/**
 * Action which grows a merged region of a grid.
 *
 * @author PUdalau
 */
public class UndoableResizeMergedRegionAction implements IUndoableGridTableAction {

    private final IGridRegion initialRegion;
    private final @Nullable IGridRegion newRegion;

    /**
     * @param initialRegion         the merged region to grow
     * @param numberOfRowsOrColumns the number of rows or columns the region grows by
     * @param isColumns             whether the region grows by columns rather than by rows
     */
    public UndoableResizeMergedRegionAction(IGridRegion initialRegion, int numberOfRowsOrColumns, boolean isColumns) {
        this.initialRegion = initialRegion;
        IGridRegion grown;
        if (isColumns) {
            grown = new GridRegion(initialRegion.getTop(),
                    initialRegion.getLeft(),
                    initialRegion.getBottom(),
                    initialRegion.getRight() + numberOfRowsOrColumns);
        } else {
            grown = new GridRegion(initialRegion.getTop(),
                    initialRegion.getLeft(),
                    initialRegion.getBottom() + numberOfRowsOrColumns,
                    initialRegion.getRight());
        }
        newRegion = GridRegionUtils.width(grown) == 1 && GridRegionUtils.height(grown) == 1 ? null : grown;
    }

    @Override
    public void doAction(IGridTable table) {
        var grid = (IWritableGrid) table.getGrid();
        grid.removeMergedRegion(initialRegion);
        if (newRegion != null) {
            grid.addMergedRegion(newRegion);
        }
    }

}
