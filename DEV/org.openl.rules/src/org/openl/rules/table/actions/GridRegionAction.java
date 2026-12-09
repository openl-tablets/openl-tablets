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
        switch (actionType) {
            case EXPAND -> resizeRegion();
            case MOVE -> moveRegion();
        }
        table.resetUri();
    }

    private void resizeRegion() {
        var r = (GridRegion) region;
        if (isColumns) {
            r.setRight(r.getRight() + increase());
        } else {
            r.setBottom(r.getBottom() + increase());
        }
    }

    private void moveRegion() {
        var r = (GridRegion) region;
        if (isColumns) {
            r.setLeft(r.getLeft() + increase());
            r.setRight(r.getRight() + increase());
        } else {
            r.setTop(r.getTop() + increase());
            r.setBottom(r.getBottom() + increase());
        }
    }

    private int increase() {
        return isInsert ? nRowsOrColumns : -nRowsOrColumns;
    }
}
