/*
 * Created on Sep 19, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.rules.table;

import java.util.ArrayList;
import java.util.List;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * @author snshor
 */
@RequiredArgsConstructor
public class GridSplitter {

    private final List<IGridTable> tables = new ArrayList<>();
    private final RegionsPool pool = new RegionsPool(null);

    private final IGrid grid;

    boolean cellIsUsed(int col, int row) {
        return pool.getRegionContaining(col, row) != null;
    }

    /**
     * Tells whether a cell is one OpenL reads as part of a table.
     *
     * <p>A cell carries content when it holds a value of its own, or when a merge spanning it starts from a cell
     * that holds one. Every other cell is blank, and a whole line of blank cells is where a table ends.
     *
     * @param grid   the grid the cell belongs to
     * @param column absolute column of the cell
     * @param row    absolute row of the cell
     */
    public static boolean containsCell(IGrid grid, int column, int row) {
        if (!grid.isEmpty(column, row)) {
            return true;// not empty cell
        }
        var region = grid.getRegionContaining(column, row);
        return region != null && !grid.isEmpty(region.getLeft(), region.getTop());// part of not empty merged cell
    }

    /**
     * Finds the table OpenL reads in an area, as {@link #split()} finds the tables of a grid.
     *
     * <p>The table starts at the first cell of the top row of the area that holds a value. It grows right and down
     * from there while its lines carry content. A row that carries content left or right of the table widens it, so
     * the top-left cell of the table may be empty.
     *
     * <p>No table starts in an area whose top row holds no value.
     *
     * @param grid the grid the area belongs to
     * @param area absolute region the table was written into
     * @return the region of the table, or {@code null} when the top row of the area holds no value
     */
    public static @Nullable IGridRegion tableAt(IGrid grid, IGridRegion area) {
        var row = area.getTop();
        for (var column = area.getLeft(); column <= area.getRight(); column++) {
            if (!grid.isEmpty(column, row)) {
                return boundaries(grid, column, row, column);
            }
        }
        return null;
    }

    private static boolean containsRow(IGrid grid, int scol, int ecol, int row) {
        for (var col = scol; col < ecol; col++) {
            if (containsCell(grid, col, row)) {
                return true;
            }
        }
        return false;
    }

    private static IGridRegion boundaries(IGrid grid, int col, int row, int endX) {
        var x = expandRight(grid, row, endX);
        int y;
        for (y = row; containsRow(grid, col, x, y); ++y) {
            var newX = expandLeft(grid, y, col);
            if (newX < col) {
                return boundaries(grid, newX, row, x);
            }

            var newEndX = expandRight(grid, y, x);
            if (newEndX > x) {
                return boundaries(grid, col, row, newEndX);
            }

        }
        return new GridRegion(row, col, y - 1, x - 1);
    }

    private static int expandLeft(IGrid grid, int y, int stX) {
        for (var x = stX; ; --x) {
            if (x <= 0) {
                return 0;
            }
            if (containsCell(grid, x - 1, y)) {
                continue;
            }
            return x;
        }

    }

    private static int expandRight(IGrid grid, int y, int x) {
        while (containsCell(grid, x, y)) {
            ++x;
        }
        return x;
    }

    public IGridTable[] split() {

        var nrows = grid.getMaxRowIndex() + 1;

        for (var row = grid.getMinRowIndex(); row < nrows; row++) {

            var ncells = grid.getMaxColumnIndex(row) + 1;
            if (ncells == 0) {
                continue;
            }

            for (var col = grid.getMinColumnIndex(row); col < ncells; col++) {

                // skip the cells that were used and empty cells
                if (cellIsUsed(col, row) || grid.isEmpty(col, row)) {
                    continue;
                }

                var table = new GridTable(boundaries(grid, col, row, col), grid);
                tables.add(table);
                pool.add(table.getRegion());
            }
        }

        return tables.toArray(IGridTable.EMPTY_GRID);

    }

}
