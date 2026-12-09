package org.openl.rules.table.actions;

import lombok.RequiredArgsConstructor;

import org.openl.rules.table.GridRegion;
import org.openl.rules.table.GridRegionUtils;
import org.openl.rules.table.IGridRegion;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.IWritableGrid;

/**
 * @author PUdalau
 */
@RequiredArgsConstructor
public class UnmergeByColumnsAction implements IUndoableGridTableAction {

    private final IGridRegion region;

    @Override
    public void doAction(IGridTable table) {
        var grid = (IWritableGrid) table.getGrid();
        for (var row = region.getTop(); row <= region.getBottom(); row++) {
            var column = region.getLeft();
            while (column < region.getRight()) {
                var mergedRegion = grid.getRegionStartingAt(column, row);
                if (mergedRegion != null && GridRegionUtils.width(mergedRegion) > 1) {
                    unmerge(grid, mergedRegion);
                    column = mergedRegion.getRight();
                }
                column++;
            }
        }
    }

    /** Splits a merged region into merges of its columns. */
    private static void unmerge(IWritableGrid grid, IGridRegion mergedRegion) {
        grid.removeMergedRegion(mergedRegion);
        // a column of a single row is a cell, not a merge
        if (GridRegionUtils.height(mergedRegion) > 1) {
            for (var i = mergedRegion.getLeft(); i <= mergedRegion.getRight(); i++) {
                grid.addMergedRegion(new GridRegion(mergedRegion.getTop(), i, mergedRegion.getBottom(), i));
            }
        }
    }

}
