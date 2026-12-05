package org.openl.rules.table.actions;

import lombok.RequiredArgsConstructor;

import org.openl.rules.table.GridRegion;
import org.openl.rules.table.IGridRegion;
import org.openl.rules.table.IGridTable;

@RequiredArgsConstructor
public class GridRegionAction implements IUndoableGridTableAction {

    public enum ActionType {
        MOVE,
        EXPAND
    }

    private final IGridRegion region;
    private final boolean isColumns;
    private final boolean isInsert;
    private final ActionType actionType;
    private final int nRowsOrColumns;

    @Override
    public void doAction(IGridTable table) {
        if (ActionType.EXPAND.equals(actionType)) {
            resizeRegion(isInsert, isColumns, nRowsOrColumns, region);
        } else if (ActionType.MOVE.equals(actionType)) {
            moveRegion(isInsert, isColumns, nRowsOrColumns, region);
        }
        table.resetUri();
    }

    public void resizeRegion(boolean isInsert, boolean isColumns, int rowsOrColumns, IGridRegion r) {
        int inc = isInsert ? rowsOrColumns : -rowsOrColumns;
        if (isColumns) {
            ((GridRegion) r).setRight(r.getRight() + inc);
        } else {
            ((GridRegion) r).setBottom(r.getBottom() + inc);
        }
    }

    public void moveRegion(boolean isInsert, boolean isColumns, int rowsOrColumns, IGridRegion r) {
        int inc = isInsert ? rowsOrColumns : -rowsOrColumns;
        if (isColumns) {
            ((GridRegion) r).setLeft(r.getLeft() + inc);
            ((GridRegion) r).setRight(r.getRight() + inc);
        } else {
            ((GridRegion) r).setTop(r.getTop() + inc);
            ((GridRegion) r).setBottom(r.getBottom() + inc);
        }
    }
}
