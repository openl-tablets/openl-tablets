package org.openl.rules.table.actions;

import java.util.Arrays;
import java.util.List;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.rules.table.GridRegionUtils;
import org.openl.rules.table.IGridRegion;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.xls.XlsSheetGridModel;

/**
 * The tables of a sheet besides the one an edit changes: as that table grows, it must leave room around them.
 *
 * <p>Finding the tables reads the whole sheet, so they are found once, when the edit first asks for room, and kept
 * for every later insert of the same edit. An edit writes its own table, moving it included, and may move the rows
 * under it down to make room for its rows, and back up to give back the rows it did not take: the tables of those
 * rows move along. Keep one for a single edit of a single table, never across edits.
 *
 * <p>The edited table is never one of them, whatever its size when they were found: its own cells never stand in
 * the way of its growth.
 *
 * @author Yury Molchan
 */
@RequiredArgsConstructor
public final class OtherTables {

    /** How many empty rows a grown table keeps above the table below it, as {@code canInsertRows} requires. */
    private static final int EMPTY_ROWS_UNDER_TABLE = 1;

    private final IGridTable table;
    private @Nullable List<IGridRegion> regions;
    /** The last row held empty under the edited table for the rows the edit adds, or {@code -1}. */
    private int heldUntil = -1;
    /** Whether the sheet refused to move its rows: it keeps them for the rest of the edit. */
    private boolean rowsStay;

    /**
     * Whether the region crosses none of the other tables.
     */
    boolean isFree(IGridRegion region) {
        return regions().stream().noneMatch(other -> GridRegionUtils.intersects(region, other));
    }

    /**
     * Moves the rows under the edited table down when the rows laid down under it have no room there, as
     * {@link UndoableInsertRowsAction#canInsertRows} tells. The table then grows where it stands, and the tables below
     * keep their distance to it.
     *
     * <p>The rows stay where they are when another table runs from the bottom row of the edited table into the rows
     * under it: moving them would cut that table in two. They also stay when the sheet has no rows for them or cannot
     * move what they hold, and while the rows the table grows into are held for it by {@link #holdRowsBelow}.
     *
     * @param nRows how many rows the table grows by
     * @return whether the rows under the table moved
     */
    boolean makeRoomBelow(int nRows) {
        var region = UndoableEditTableAction.getOriginalRegion(table);
        var bottom = region.getBottom();
        var free = freeRowsBelow(region);
        // rows held for the edit leave the empty row it needs under them, so they are room enough
        var roomy = UndoableInsertRowsAction.canInsertRows(table, nRows, this) || heldUntil >= bottom + nRows;
        if (roomy || rowsStay || crossesBelow(bottom)) {
            return false;
        }
        // the empty row a grown table needs under it, when the table below stands right under the edited one
        var offset = nRows + Math.max(0, EMPTY_ROWS_UNDER_TABLE - free);
        rowsStay = !moveRows(bottom + 1, offset);
        if (!rowsStay) {
            rowsMoved(bottom + 1, offset);
        }
        return !rowsStay;
    }

    /**
     * Makes room under the edited table for the rows the edit is about to add one by one, as {@link #makeRoomBelow}
     * makes it for all of them at once, and holds it for them. The rows under the table move once, not once for every
     * row.
     *
     * <p>Every edit that holds rows gives back the ones it does not take with {@link #releaseRowsBelow}.
     *
     * @param nRows how many rows the edit is expected to add
     */
    public void holdRowsBelow(int nRows) {
        var bottom = UndoableEditTableAction.getOriginalRegion(table).getBottom();
        if (nRows > 0 && makeRoomBelow(nRows)) {
            heldUntil = bottom + nRows;
        }
    }

    /**
     * Gives back the rows held under the edited table by {@link #holdRowsBelow} that the edit did not take: the rows
     * under them move back up, so the tables below stand as far from the table as they did. Does nothing when no row
     * is held.
     */
    public void releaseRowsBelow() {
        var lastHeld = heldUntil;
        heldUntil = -1;
        var unused = lastHeld - UndoableEditTableAction.getOriginalRegion(table).getBottom();
        if (unused > 0 && moveRows(lastHeld + 1, -unused)) {
            rowsMoved(lastHeld + 1, -unused);
        }
    }

    /**
     * Moves the rows of the sheet of the edited table, as {@link XlsSheetGridModel#moveRows} does. Only a sheet of a
     * workbook has rows to move: any other grid holds no table beside the edited one.
     */
    private boolean moveRows(int firstRow, int offset) {
        return table.getGrid() instanceof XlsSheetGridModel sheet && sheet.moveRows(firstRow, offset);
    }

    /**
     * Whether one of the other tables runs over both the row and the row under it, so moving the rows under the row
     * down would cut that table in two.
     */
    private boolean crossesBelow(int row) {
        return regions().stream().anyMatch(other -> other.getTop() <= row && other.getBottom() > row);
    }

    /**
     * How many empty rows lie under a region before the first of the other tables standing in its columns or in the
     * column on either side of it, or {@link Integer#MAX_VALUE} when none stands under it.
     */
    private int freeRowsBelow(IGridRegion region) {
        return regions().stream()
                .filter(other -> other.getTop() > region.getBottom())
                .filter(other -> other.getRight() >= region.getLeft() - 1 && other.getLeft() <= region.getRight() + 1)
                .mapToInt(other -> other.getTop() - region.getBottom() - 1)
                .min()
                .orElse(Integer.MAX_VALUE);
    }

    /**
     * Follows the tables of the rows moved: every table starting on the first moved row or below goes down by the
     * offset, or up when it is negative. The rows held for the edited table move along.
     */
    private void rowsMoved(int firstRow, int offset) {
        regions = regions().stream()
                .map(other -> other.getTop() < firstRow ? other : GridRegionUtils.move(other, 0, offset))
                .toList();
        if (heldUntil >= firstRow) {
            heldUntil += offset;
        }
    }

    private List<IGridRegion> regions() {
        if (regions == null) {
            var own = UndoableEditTableAction.getOriginalRegion(table);
            regions = Arrays.stream(table.getGrid().getTables())
                    .map(IGridTable::getRegion)
                    .filter(other -> !GridRegionUtils.intersects(other, own))
                    .toList();
        }
        return regions;
    }
}
