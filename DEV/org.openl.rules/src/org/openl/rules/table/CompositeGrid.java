/**
 * Created Apr 27, 2007
 */
package org.openl.rules.table;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import lombok.Getter;

import org.openl.rules.table.xls.XlsSheetGridModel;

/**
 * An {@link IGrid} implementation that composes several {@link IGridTable} together.<br>
 * It is possible to compose from top to bottom and from left to right by {@link #vertical} flag.<br>
 * Tables are composing one by one, without gaps.<br>
 * When this grid composes the tables from top to bottom, it adds blank cells to the right of a narrow table.<br>
 * When this grid composes the tables from left to right, it reads the cells below a short table from the sheet.<br>
 *
 * @author snshor
 */
public class CompositeGrid extends AGrid {

    @Getter
    private final IGridTable[] gridTables;

    /**
     * Regions on current grid, to which each grid table belongs to. So, the first gridTable belongs to first
     * mappedRegion
     */
    private IGridRegion[] mappedRegions;

    private IGridRegion[] mergedRegions;

    /** The merged regions by the cells they cover, so a cell finds its region without a look through all of them. */
    private final RegionsPool mergedRegionsPool = new RegionsPool();

    /**
     * Indicates in which direction we are going to compose the tables. If true, we are going to compose up to down. If
     * false, we are going to compose from left to right.
     */
    private final boolean vertical;

    @Getter
    private int width;

    @Getter
    private int height;

    /**
     * @param tables   Tables to be composed.
     * @param vertical see {@link #vertical}
     */
    public CompositeGrid(IGridTable[] tables, boolean vertical) {
        this.gridTables = tables;
        this.vertical = vertical;
        init();
    }

    @Override
    public ICell getCell(int column, int row) {
        var t = transform(column, row);
        if (t == null) {
            return null;
        }
        // These cells of the sheet can belong to a different table
        var delegate = (t.besideTable() ? VirtualGrid.EMPTY : t.grid()).getCell(t.col(), t.row());
        return new CompositeCell(column, row, getRegionContaining(column, row), delegate, t.gridTable());
    }

    @Override
    public int getMaxColumnIndex(int row) {
        return width - 1;
    }

    @Override
    public int getMaxRowIndex() {
        return height - 1;
    }

    @Override
    public IGridRegion getMergedRegion(int i) {
        return mergedRegions[i];
    }

    @Override
    public IGridRegion getRegionContaining(int col, int row) {
        return mergedRegionsPool.getRegionContaining(col, row);
    }

    @Override
    public int getMinColumnIndex(int row) {
        return 0;
    }

    @Override
    public int getMinRowIndex() {
        return 0;
    }

    @Override
    public int getNumberOfMergedRegions() {
        return mergedRegions.length;
    }

    @Override
    public String getRangeUri(int colStart, int rowStart, int colEnd, int rowEnd) {
        var t1 = transform(colStart, rowStart);
        var t2 = transform(colEnd, rowEnd);
        if (t1 == null || t2 == null) {
            return null;
        }
        if (t1.grid() != t2.grid() || isGenerated(t1.grid()) || isGenerated(t2.grid())) {
            // try to find some range in real table
            var h = 0;
            var w = 0;
            for (IGridTable gridTable : gridTables) {
                if (isGenerated(gridTable.getGrid())) {
                    h += gridTable.getHeight();
                    w += gridTable.getWidth();
                } else {
                    Transform g1;
                    Transform g2;
                    if (vertical) {
                        g1 = transform(colStart, h);
                        g2 = transform(colEnd, h);
                    } else {
                        g1 = transform(w, rowStart);
                        g2 = transform(w, rowEnd);
                    }
                    return g1.grid().getRangeUri(g1.col(), g1.row(), g2.col(), g2.row());
                }
            }
        }
        return t1.grid().getRangeUri(t1.col(), t1.row(), t2.col(), t2.row());
    }

    private boolean isGenerated(IGrid grid) {
        return grid instanceof VirtualGrid
                || grid instanceof XlsSheetGridModel model && model.getSheetSource().getWorkbookSource().getUri() == null;
    }

    @Override
    public String getUri() {
        var t = transform(0, 0);
        return t == null ? null : t.grid().getUri();
    }

    private void init() {
        initWidthAndHeight();

        initMappedRegions();

        initMergedRegions();
    }

    /**
     * If there were merged regions on the source table grids, that were belonging to tables we need to move it to
     * current grid.
     */
    private void initMergedRegions() {
        var mergedRegionsList = new ArrayList<IGridRegion>();

        // hash set of source grids for every table
        Set<IGrid> gridSet = getGridSet();

        for (IGrid grid : gridSet) {
            for (var i = 0; i < grid.getNumberOfMergedRegions(); i++) {

                // get each merged region from the grid
                var mergedRegion = grid.getMergedRegion(i);

                for (var j = 0; j < gridTables.length; j++) {
                    // check if table belongs to grid
                    if (gridTables[j].getGrid() != grid) {
                        continue;
                    }

                    addMovedMergedRegion(mergedRegionsList, mergedRegion, j);
                }
            }
        }
        mergedRegions = mergedRegionsList.toArray(IGridRegion.EMPTY_REGION);
        mergedRegionsList.forEach(mergedRegionsPool::add);
    }

    /**
     * Moves the part of a merged region that is inside the table with the given index to the place of that table in
     * the current grid.
     */
    private void addMovedMergedRegion(List<IGridRegion> mergedRegionsList, IGridRegion mergedRegion, int j) {
        // the region of the table on its sheet, where the merged regions are: a transposed table states its region
        // with the rows and the columns swapped, as transform() reads it
        var tableRegion = gridTables[j].isNormalOrientation()
                ? gridTables[j].getRegion()
                : gridTables[j].transpose().getRegion();

        // check if merged region on the sheet belongs to table
        // region
        IGridRegion intersection = GridRegionUtils.intersect(mergedRegion, tableRegion);

        if (intersection != null) {
            if (!gridTables[j].isNormalOrientation()) {
                var left = intersection.getTop();
                var top = intersection.getLeft();

                var right = intersection.getBottom();
                var bottom = intersection.getRight();

                intersection = new GridRegion(top, left, bottom, right);
            }
            // there is an intersection between merged region and
            // table region
            // and we need to move merged region to current grid.
            // calculate horizontal and vertical steps for moving.
            int dx;
            int dy;
            if (!gridTables[j].isNormalOrientation()) {
                dx = mappedRegions[j].getLeft() - tableRegion.getTop();
                dy = mappedRegions[j].getTop() - tableRegion.getLeft();
            } else {
                dx = mappedRegions[j].getLeft() - tableRegion.getLeft();
                dy = mappedRegions[j].getTop() - tableRegion.getTop();
            }

            // move intersection from one place to another.
            IGridRegion moved = GridRegionUtils.move(intersection, dx, dy);
            mergedRegionsList.add(moved);
        }
    }

    private Set<IGrid> getGridSet() {
        return Arrays.stream(gridTables).map(IGridTable::getGrid).collect(Collectors.toSet());
    }

    /**
     * Gets the regions from grid tables, and according it initialize regions on current grid.
     */
    private void initMappedRegions() {
        mappedRegions = new GridRegion[gridTables.length];

        var w = 0;
        var h = 0;

        for (var i = 0; i < gridTables.length; i++) {
            var reg = gridTables[i].getRegion();
            GridRegion mapped;
            int last = i == gridTables.length - 1 ? 1 : 0;

            if (vertical) {
                var rh = GridRegionUtils.height(reg);
                mapped = new GridRegion(h, 0, h + rh - 1 + last, width);

                h += rh;
            } else {
                var rw = GridRegionUtils.width(reg);
                mapped = new GridRegion(0, w, height, w + rw - 1 + last);

                w += rw;

            }
            mappedRegions[i] = mapped;
        }
    }

    /**
     * Initialize width and height of current grid. According to the compose direction.
     */
    private void initWidthAndHeight() {
        for (IGridTable gridTable : gridTables) {
            var reg = gridTable.getRegion();
            if (vertical) {
                height += GridRegionUtils.height(reg);
                width = Math.max(width, GridRegionUtils.width(reg));
            } else {
                width += GridRegionUtils.width(reg);
                height = Math.max(height, GridRegionUtils.height(reg));
            }
        }
    }

    @Override
    public boolean isEmpty(int col, int row) {
        var t = transform(col, row);
        return t == null || t.besideTable() || t.grid().isEmpty(t.col(), t.row());
    }

    /**
     * Transformes current grid coordinates to appropriate table coordinates.
     *
     * @param col grid column index
     * @param row grid row index
     * @return {@link Transform} that contains coordinates to cell in the appropriate grid.
     */
    public Transform transform(int col, int row) {
        for (var i = 0; i < mappedRegions.length; i++) {
            // find the region to which this coordinates belong to
            if (GridRegionUtils.contains(mappedRegions[i], col, row)) {
                // transform grid coordinates to table grid one: the region of a transposed table is read on its
                // sheet, where the rows and the columns are swapped
                int transformedCol;
                int transformedRow;
                if (gridTables[i].isNormalOrientation()) {
                    var reg = gridTables[i].getRegion();
                    transformedCol = reg.getLeft() + col - mappedRegions[i].getLeft();
                    transformedRow = reg.getTop() + row - mappedRegions[i].getTop();
                } else {
                    var reg = gridTables[i].transpose().getRegion();
                    transformedCol = reg.getLeft() + row - mappedRegions[i].getTop();
                    transformedRow = reg.getTop() + col - mappedRegions[i].getLeft();
                }

                // return the transformer, with coordinates to source cell.
                var besideTable = vertical && col >= gridTables[i].getWidth();
                return new Transform(gridTables[i], transformedCol, transformedRow, besideTable);
            }
        }

        return null;
    }

    /**
     * The location of a cell of this grid on the sheet of its table.
     *
     * @param besideTable {@code true} if the cell is to the right of a narrow table. Such a cell is not a part of the
     *                    table.
     */
    protected record Transform(IGridTable gridTable, int col, int row, boolean besideTable) {

        public IGrid grid() {
            return gridTable.getGrid();
        }
    }
}
