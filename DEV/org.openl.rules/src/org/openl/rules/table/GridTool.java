package org.openl.rules.table;

import static org.openl.rules.table.actions.UndoableEditTableAction.COLUMNS;
import static org.openl.rules.table.actions.UndoableEditTableAction.INSERT;
import static org.openl.rules.table.actions.UndoableEditTableAction.REMOVE;
import static org.openl.rules.table.actions.UndoableEditTableAction.ROWS;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.jspecify.annotations.Nullable;

import org.openl.rules.lang.xls.types.meta.MetaInfoWriter;
import org.openl.rules.table.CellMove.Axis;
import org.openl.rules.table.actions.AUndoableCellAction;
import org.openl.rules.table.actions.GridRegionAction;
import org.openl.rules.table.actions.IUndoableGridTableAction;
import org.openl.rules.table.actions.MergeCellsAction;
import org.openl.rules.table.actions.SetBorderStyleAction;
import org.openl.rules.table.actions.UndoableClearAction;
import org.openl.rules.table.actions.UndoableCompositeAction;
import org.openl.rules.table.actions.UndoableCopyValueAction;
import org.openl.rules.table.actions.UndoableResizeMergedRegionAction;
import org.openl.rules.table.actions.UndoableSetValueAction;
import org.openl.rules.table.actions.UndoableShiftValueAction;
import org.openl.rules.table.actions.UnmergeByColumnsAction;
import org.openl.rules.table.ui.CellStyle;

/**
 * Created by ymolchan on 8/13/2014.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class GridTool {

    private static final String PROPERTIES_SECTION_NAME = "properties";

    /**
     * Searches all merged regions inside the specified region of table for regions that grow over inserted lines.
     *
     * <p>Removal does not come here: {@link #shrinkMergedRegions} fits the merges to the lines taken away.
     *
     * @param grid                  Current writable grid.
     * @param firstRowOrColumn      Index of row or column for insertion.
     * @param numberOfRowsOrColumns Number of elements to insert.
     * @param isColumns             Flag that defines direction of insertion.
     * @param regionOfTable         Region of current table.
     * @param metaInfoWriter        Needed to save meta info changes
     * @return All actions to resize merged regions.
     */
    private static List<IUndoableGridTableAction> resizeMergedRegions(IGrid grid,
                                                                      int firstRowOrColumn,
                                                                      int numberOfRowsOrColumns,
                                                                      boolean isColumns,
                                                                      IGridRegion regionOfTable,
                                                                      MetaInfoWriter metaInfoWriter) {
        var resizeActions = new ArrayList<IUndoableGridTableAction>();
        for (var i = 0; i < grid.getNumberOfMergedRegions(); i++) {
            var existingMergedRegion = grid.getMergedRegion(i);
            // merged region is contained by region of grid
            if (GridRegionUtils.contains(regionOfTable, existingMergedRegion.getLeft(), existingMergedRegion.getTop())
                    && isRegionMustBeResized(existingMergedRegion,
                    firstRowOrColumn,
                    numberOfRowsOrColumns,
                    isColumns,
                    regionOfTable)) {
                var oldCellStyle = grid
                        .getCell(existingMergedRegion.getLeft(), existingMergedRegion.getBottom())
                        .getStyle();

                if (!isColumns) {
                    for (var j = 1; j <= numberOfRowsOrColumns; j++) {
                        grid.getCell(existingMergedRegion.getLeft(), existingMergedRegion.getBottom() + 1)
                                .getStyle();
                        resizeActions.add(new SetBorderStyleAction(existingMergedRegion.getLeft(),
                                existingMergedRegion.getBottom() + j,
                                oldCellStyle,
                                metaInfoWriter));
                    }
                }

                resizeActions.add(new UndoableResizeMergedRegionAction(existingMergedRegion,
                        numberOfRowsOrColumns,
                        INSERT,
                        isColumns));
            }
        }
        return resizeActions;
    }

    /**
     * Whether the merged region grows over the lines being laid down at that place, and so comes to hold them.
     *
     * <p>A merge reaching further than what is written grows with it; one exactly as long is replaced instead —
     * if we remove all rows/columns of a region then the region must be deleted, not resized. Shared with
     * whoever must know, before a line is written, whether the table will still hold it.
     *
     * @param region                the merged region to ask about
     * @param firstRowOrColumn      the line being laid down, counted from the table's own first line
     * @param numberOfRowsOrColumns how many lines are laid down there
     * @param isColumns             whether the lines are columns rather than rows
     * @param regionOfTable         the table the lines are laid down in
     */
    public static boolean isRegionMustBeResized(IGridRegion region,
                                                 int firstRowOrColumn,
                                                 int numberOfRowsOrColumns,
                                                 boolean isColumns,
                                                 IGridRegion regionOfTable) {
        if (isColumns) {
            // merged region contains column which we copy/remove
            return GridRegionUtils.width(region) > numberOfRowsOrColumns && GridRegionUtils.contains(region, regionOfTable.getLeft() + firstRowOrColumn, region.getTop());
        }
        // merged region contains row which we copy/remove
        return GridRegionUtils.height(region) > numberOfRowsOrColumns && GridRegionUtils.contains(region, region.getLeft(), regionOfTable.getTop() + firstRowOrColumn);
    }

    /**
     * The parts of a table region outside a block of its rows: the rows above the block and the rows under it. A
     * column inserted or removed moves the cells of these parts only, so the block, such as the properties of the
     * table, keeps its cells where they are.
     *
     * @param keptFrom  the first row of the block, counted from the first row of the table
     * @param keptCount how many rows the block has; 0 for no block, which leaves the whole region
     */
    public static List<IGridRegion> outsideRows(IGridRegion region, int keptFrom, int keptCount) {
        if (keptCount <= 0) {
            return List.of(region);
        }
        var parts = new ArrayList<IGridRegion>(2);
        var keptTop = region.getTop() + keptFrom;
        var keptBottom = keptTop + keptCount - 1;
        if (keptTop > region.getTop()) {
            parts.add(new GridRegion(region.getTop(), region.getLeft(), keptTop - 1, region.getRight()));
        }
        if (keptBottom < region.getBottom()) {
            parts.add(new GridRegion(keptBottom + 1, region.getLeft(), region.getBottom(), region.getRight()));
        }
        return parts;
    }

    public static IUndoableGridTableAction insertColumns(int nCols,
                                                         int beforeColumns,
                                                         IGridRegion region,
                                                         IGrid grid,
                                                         MetaInfoWriter metaInfoWriter) {
        var h = GridRegionUtils.height(region);
        var w = GridRegionUtils.width(region);
        var columnsToMove = w - beforeColumns;

        var actions = new ArrayList<IUndoableGridTableAction>(h * columnsToMove);

        var firstToMove = region.getLeft() + beforeColumns;
        var colTo = firstToMove + nCols;
        var top = region.getTop();
        // shift cells by column, copy cells of inserted column and resize merged regions after
        actions.addAll(shiftColumns(colTo, nCols, INSERT, region, grid, metaInfoWriter));
        var block = new CellBlock(firstToMove, top, colTo, top, nCols, h);
        actions.addAll(copyCells(block, grid, metaInfoWriter));
        actions.addAll(resizeMergedRegions(grid, beforeColumns, nCols, COLUMNS, region, metaInfoWriter));
        actions.addAll(emptyCells(block, grid, true, COLUMNS, metaInfoWriter));
        actions.add(moveReferences(new CellMove.Shift(region, Axis.COLUMNS, firstToMove, nCols)));

        return new UndoableCompositeAction(actions);
    }

    public static IUndoableGridTableAction insertRows(int nRows,
                                                      int afterRow,
                                                      IGridRegion region,
                                                      IGrid grid,
                                                      MetaInfoWriter metaInfoWriter) {
        return insertRows(nRows, afterRow, region, grid, false, metaInfoWriter);
    }

    private static IUndoableGridTableAction insertRows(int nRows,
                                                       int row,
                                                       IGridRegion region,
                                                       IGrid grid,
                                                       boolean before,
                                                       MetaInfoWriter metaInfoWriter) {
        var actions = insertedRows(nRows, row, region, grid, before, metaInfoWriter);
        // Rows laid down before a row move it down with the rows under it
        var firstMoved = region.getTop() + row + (before ? 0 : nRows);
        actions.add(moveReferences(new CellMove.Shift(region, Axis.ROWS, firstMoved, nRows)));
        return new UndoableCompositeAction(actions);
    }

    /**
     * The cells of rows laid down at a row of the table and of the rows they move down, the formulas that refer to
     * them aside.
     */
    private static List<IUndoableGridTableAction> insertedRows(int nRows,
                                                               int row,
                                                               IGridRegion region,
                                                               IGrid grid,
                                                               boolean before,
                                                               MetaInfoWriter metaInfoWriter) {
        var actions = new ArrayList<IUndoableGridTableAction>(
                GridRegionUtils.width(region) * (GridRegionUtils.height(region) - row));
        // Shift cells by row, copy cells of inserted row and resize merged regions after
        actions.addAll(shiftRows(region.getTop() + row + nRows, nRows, INSERT, region, grid, metaInfoWriter));
        actions.addAll(layRows(nRows, row, region, grid, before, metaInfoWriter));
        return actions;
    }

    /**
     * Lays rows down one after another under a row of the table, as that many single-row inserts would: each new row
     * takes the look of the row above it, and a merge ending on that row grows over it.
     *
     * <p>The rows under the place move down once, by the whole block, where single-row inserts would move them once
     * for every row: on a long table that is most of the time an insert takes. Both leave every cell, merge and
     * comment the same as long as no merged region reaches below the place: a cell a merge covers takes its look from
     * the cell it moves onto, which differs between the two. A table with such a merge takes the rows one at a time.
     *
     * <p>The grid is read when the action runs, as each single-row insert reads it after the one before.
     *
     * @param nRows    how many rows are laid down
     * @param afterRow the row the first new row goes under, counted from the first row of the table
     * @param region   the region of the whole table
     */
    public static IUndoableGridTableAction insertRowsOneAfterAnother(int nRows,
                                                                     int afterRow,
                                                                     IGridRegion region,
                                                                     IGrid grid,
                                                                     MetaInfoWriter metaInfoWriter) {
        return table -> {
            var place = region.getTop() + afterRow;
            if (hasMergeUnder(grid, region, place)) {
                for (var row = 0; row < nRows; row++) {
                    new UndoableCompositeAction(
                            insertedRows(1, afterRow + row, grownBy(region, row), grid, false, metaInfoWriter))
                            .doAction(table);
                }
            } else {
                new UndoableCompositeAction(shiftRows(place + 1, nRows, INSERT, region, grid, metaInfoWriter))
                        .doAction(table);
                var grown = grownBy(region, nRows);
                for (var row = 0; row < nRows; row++) {
                    new UndoableCompositeAction(layRows(1, afterRow + row, grown, grid, false, metaInfoWriter))
                            .doAction(table);
                }
            }
            // The formulas follow the rows under the place once, for the whole block
            moveReferences(new CellMove.Shift(region, Axis.ROWS, place + 1, nRows)).doAction(table);
        };
    }

    /**
     * The cells of rows laid down under a row of the table: they take the look of the rows from that one on, and the
     * merges reaching that row grow over them.
     */
    private static List<IUndoableGridTableAction> layRows(int nRows,
                                                          int row,
                                                          IGridRegion region,
                                                          IGrid grid,
                                                          boolean before,
                                                          MetaInfoWriter metaInfoWriter) {
        var above = region.getTop() + row;
        var left = region.getLeft();
        var block = new CellBlock(left, above, left, above + nRows, GridRegionUtils.width(region), nRows);
        var actions = new ArrayList<IUndoableGridTableAction>();
        actions.addAll(copyCells(block, grid, metaInfoWriter));
        actions.addAll(resizeMergedRegions(grid, row, nRows, ROWS, region, metaInfoWriter));
        actions.addAll(emptyCells(block, grid, before, ROWS, metaInfoWriter));
        return actions;
    }

    /**
     * Whether a merged region over the table reaches below the given row of it.
     */
    private static boolean hasMergeUnder(IGrid grid, IGridRegion table, int row) {
        return IntStream.range(0, grid.getNumberOfMergedRegions())
                .mapToObj(grid::getMergedRegion)
                .anyMatch(merge -> merge.getBottom() > row && merge.getTop() <= table.getBottom()
                        && merge.getLeft() <= table.getRight() && merge.getRight() >= table.getLeft());
    }

    private static IGridRegion grownBy(IGridRegion region, int rows) {
        return new GridRegion(region.getTop(), region.getLeft(), region.getBottom() + rows, region.getRight());
    }

    /**
     * A block of cells that moves from one top-left cell to another.
     */
    private record CellBlock(int colFrom, int rowFrom, int colTo, int rowTo, int nCols, int nRows) {
    }

    private static List<IUndoableGridTableAction> copyCells(CellBlock block,
                                                            IGrid grid,
                                                            MetaInfoWriter metaInfoWriter) {
        var actions = new ArrayList<IUndoableGridTableAction>();
        for (var i = block.nCols() - 1; i >= 0; i--) {
            for (var j = block.nRows() - 1; j >= 0; j--) {
                var cFrom = block.colFrom() + i;
                var rFrom = block.rowFrom() + j;
                var cTo = block.colTo() + i;
                var rTo = block.rowTo() + j;
                if (!grid.isInOneMergedRegion(cFrom, rFrom, cTo, rTo)) {
                    actions.add(new UndoableCopyValueAction(cFrom, rFrom, cTo, rTo, metaInfoWriter));
                }
            }
        }
        return actions;
    }

    private static List<IUndoableGridTableAction> emptyCells(CellBlock block,
                                                             IGrid grid,
                                                             boolean before,
                                                             boolean isColumns,
                                                             MetaInfoWriter metaInfoWriter) {
        var actions = new ArrayList<IUndoableGridTableAction>();
        for (var i = block.nCols() - 1; i >= 0; i--) {
            for (var j = block.nRows() - 1; j >= 0; j--) {
                var cFrom = block.colFrom() + i;
                var rFrom = block.rowFrom() + j;
                if (isColumns) {
                    if (isClearable(grid, cFrom, rFrom, block.nCols(), block.nRows())) {
                        actions.add(new UndoableSetValueAction(cFrom, rFrom, null, metaInfoWriter));
                    }
                } else {
                    var cTo = block.colTo() + i;
                    var rTo = block.rowTo() + j;
                    if (!grid.isInOneMergedRegion(cFrom, rFrom, cTo, rTo)) {
                        actions.add(emptyCellAction(before, cFrom, rFrom, cTo, rTo, metaInfoWriter));
                    }
                }
            }
        }
        return actions;
    }

    /**
     * Creates the action that empties the source cell when cells are inserted before it, or the target cell
     * otherwise.
     */
    private static IUndoableGridTableAction emptyCellAction(boolean before,
                                                            int cFrom,
                                                            int rFrom,
                                                            int cTo,
                                                            int rTo,
                                                            MetaInfoWriter metaInfoWriter) {
        int col;
        int row;
        if (before) {
            col = cFrom;
            row = rFrom;
        } else {
            col = cTo;
            row = rTo;
        }
        return new UndoableSetValueAction(col, row, null, metaInfoWriter);
    }

    /**
     * Checks whether the cell can be cleared within a region of the given size.
     */
    private static boolean isClearable(IGrid grid, int col, int row, int nCols, int nRows) {
        if (grid.isTopLeftCellInMergedRegion(col, row)) {
            var cell = grid.getCell(col, row);
            // Don't clear merged cells which are bigger than the cleaned region.
            return cell.getHeight() <= nRows && cell.getWidth() <= nCols;
        }
        // Don't clear middle of the merged cells.
        return !grid.isPartOfTheMergedRegion(col, row);
    }

    /**
     * @return null if set new property with empty or same value
     */
    public static @Nullable IUndoableGridTableAction insertProp(IGridRegion tableRegion,
                                                                IGrid grid,
                                                                String newPropName,
                                                                @Nullable Object newPropValue,
                                                                MetaInfoWriter metaInfoWriter) {
        if (newPropValue == null) {
            return null;
        }

        var propertyRowIndex = getPropertyRowIndex(tableRegion, grid, newPropName);
        if (propertyRowIndex > 0) {
            return setExistingPropertyValue(tableRegion, grid, newPropValue, propertyRowIndex, metaInfoWriter);
        }
        return insertNewProperty(tableRegion, grid, newPropName, newPropValue, metaInfoWriter);
    }

    public static int getPropertyRowIndex(IGridRegion tableRegion, IGrid grid, String newPropName) {
        var leftCell = tableRegion.getLeft();
        var topCell = tableRegion.getTop();
        var firstPropertyRow = GridRegionUtils.height(grid.getCell(leftCell, topCell).getAbsoluteRegion());
        var propsHeader = grid.getCell(leftCell, topCell + firstPropertyRow).getStringValue();
        if (tableWithoutPropertySection(propsHeader)) {
            return -1;
        }
        var propsTop = topCell + firstPropertyRow;
        var propsCount = grid.getCell(leftCell, propsTop).getHeight();
        var propNameCellOffset = grid.getCell(leftCell, propsTop).getWidth();
        for (var i = 0; i < propsCount; i++) {
            var propNameFromTable = grid.getCell(leftCell + propNameCellOffset, propsTop + i).getStringValue();
            if (propNameFromTable != null && propNameFromTable.equals(newPropName)) {
                return propsTop + i;
            }
        }
        return -1;
    }

    private static IUndoableGridTableAction setExistingPropertyValue(IGridRegion tableRegion,
                                                                     IGrid grid,
                                                                     Object newPropValue,
                                                                     int propertyRowIndex,
                                                                     MetaInfoWriter metaInfoWriter) {
        var leftCell = tableRegion.getLeft();
        var topCell = tableRegion.getTop();
        var propsTop = topCell + GridRegionUtils.height(grid.getCell(leftCell, topCell).getAbsoluteRegion());
        var propNameCellOffset = grid.getCell(leftCell, propsTop).getWidth();
        var propValueCellOffset = propNameCellOffset + grid.getCell(leftCell + propNameCellOffset, propsTop)
                .getWidth();

        var propValueFromTable = grid.getCell(leftCell + propValueCellOffset, propertyRowIndex).getObjectValue();
        if (propValueFromTable != null && propValueFromTable.equals(newPropValue)) {
            // Property with such name and value already exists
            return null;
        }
        return new UndoableSetValueAction(leftCell + propValueCellOffset,
                propertyRowIndex,
                newPropValue,
                metaInfoWriter);
    }

    private static IUndoableGridTableAction insertNewProperty(IGridRegion tableRegion,
                                                              IGrid grid,
                                                              String newPropName,
                                                              Object newPropValue,
                                                              MetaInfoWriter metaInfoWriter) {
        var leftCell = tableRegion.getLeft();
        var topCell = tableRegion.getTop();
        var firstPropertyRow = GridRegionUtils.height(grid.getCell(leftCell, topCell).getAbsoluteRegion());

        var rowsToMove = GridRegionUtils.height(tableRegion) - firstPropertyRow;
        var actions = new ArrayList<IUndoableGridTableAction>(GridRegionUtils.width(tableRegion) * rowsToMove);

        var propsHeader = grid.getCell(leftCell, topCell + firstPropertyRow).getStringValue();
        int propNameCellOffset;
        int propValueCellOffset;

        if (tableWithoutPropertySection(propsHeader)) {
            var startRow = tableRegion.getTop() + firstPropertyRow;
            actions.addAll(shiftRows(startRow, 1, INSERT, tableRegion, grid, metaInfoWriter));
            actions.add(moveReferences(new CellMove.Shift(tableRegion, Axis.ROWS, startRow, 1)));
            actions.add(createPropertiesSection(tableRegion, grid, metaInfoWriter));
            propNameCellOffset = 1;
            propValueCellOffset = 2;
        } else {
            actions.add(insertRows(1, firstPropertyRow, tableRegion, grid, true, metaInfoWriter));
            actions.add(resizePropertiesHeader(tableRegion, grid, metaInfoWriter));
            propNameCellOffset = grid.getCell(leftCell, topCell + firstPropertyRow).getWidth();
            propValueCellOffset = propNameCellOffset + grid
                    .getCell(leftCell + propNameCellOffset, topCell + firstPropertyRow)
                    .getWidth();
        }

        // The new row is emptied, but an emptied cell keeps the meta info of the property it pushed down, whose type
        // the new value would be read as
        var propertyRow = topCell + firstPropertyRow;
        var nameColumn = leftCell + propNameCellOffset;
        var valueColumn = leftCell + propValueCellOffset;
        actions.add(table -> metaInfoWriter.setMetaInfo(propertyRow, nameColumn, null));
        actions.add(table -> metaInfoWriter.setMetaInfo(propertyRow, valueColumn, null));

        actions.add(new UndoableSetValueAction(nameColumn, propertyRow, newPropName, metaInfoWriter));
        actions.add(new UndoableSetValueAction(valueColumn, propertyRow, newPropValue, metaInfoWriter));
        return new UndoableCompositeAction(actions);
    }

    private static IUndoableGridTableAction createPropertiesSection(IGridRegion tableRegion,
                                                                    IGrid grid,
                                                                    MetaInfoWriter metaInfoWriter) {
        var regionWidth = GridRegionUtils.width(tableRegion);
        var leftCell = tableRegion.getLeft();
        var topCell = tableRegion.getTop();
        var headerRegion = grid.getCell(leftCell, topCell).getAbsoluteRegion();

        var actions = new ArrayList<IUndoableGridTableAction>();

        actions.add(new SetBorderStyleAction(leftCell,
                headerRegion.getBottom() + 1,
                makeNewPropStyle(grid, leftCell, headerRegion.getBottom() + 1, leftCell, regionWidth),
                metaInfoWriter));
        actions.add(new UnmergeByColumnsAction(new GridRegion(headerRegion.getBottom() + 1,
                leftCell,
                headerRegion.getBottom() + 1,
                tableRegion.getRight())));
        actions.add(new UndoableSetValueAction(leftCell,
                headerRegion.getBottom() + 1,
                PROPERTIES_SECTION_NAME,
                metaInfoWriter));

        // clear cells for properties
        for (var prpCell = leftCell + 1; prpCell < leftCell + regionWidth; prpCell++) {
            actions.add(new UndoableClearAction(prpCell, headerRegion.getBottom() + 1, metaInfoWriter));
        }

        if (regionWidth >= 3) {
            // set cell style
            // leftCell + 2 - this is index of last property column
            for (var j = leftCell + 2; j < leftCell + regionWidth; j++) {
                actions.add(new SetBorderStyleAction(j,
                        headerRegion.getBottom() + 1,
                        makeNewPropStyle(grid, j, headerRegion.getBottom() + 1, leftCell, regionWidth),
                        metaInfoWriter));
            }
        } else {
            // expand table by including neighboring cell in merged
            // regions, width will equal 3
            var propSize = 3;

            actions
                    .add(new MergeCellsAction(new GridRegion(topCell, leftCell, headerRegion.getBottom(), leftCell + 2)));

            // add style for expanded header's and properties's cells
            for (var row = topCell; row < tableRegion.getBottom(); row++) {
                addExpandedCellsStyle(actions, grid, row, row, leftCell, regionWidth, metaInfoWriter);
            }

            // add style for expanded others cells
            for (var row = topCell + 1; row < tableRegion.getBottom(); row++) {
                addExpandedCellsStyle(actions, grid, row, row + 1, leftCell, regionWidth, metaInfoWriter);
            }

            // merge right cells in each row
            IGridRegion cellToExpandRegion;
            for (var row = headerRegion.getBottom() + 1; row < tableRegion
                    .getBottom(); row = cellToExpandRegion.getBottom() + 1) {
                cellToExpandRegion = grid.getCell(leftCell + regionWidth - 1, row).getAbsoluteRegion();

                actions.add(new MergeCellsAction(new GridRegion(row + 1,
                        cellToExpandRegion.getLeft(),
                        cellToExpandRegion.getBottom() + 1,
                        leftCell + 2)));

                actions.add(new SetBorderStyleAction(leftCell + 2,
                        topCell,
                        grid.getCell(leftCell + regionWidth - 1, topCell).getStyle(),
                        metaInfoWriter));
            }

            actions.add(new GridRegionAction(tableRegion,
                    COLUMNS,
                    INSERT,
                    GridRegionAction.ActionType.EXPAND,
                    propSize - regionWidth));
        }

        return new UndoableCompositeAction(actions);
    }

    /**
     * Styles the cells a table is expanded by in a row like the last cell of the given row of the table.
     */
    private static void addExpandedCellsStyle(List<IUndoableGridTableAction> actions,
                                              IGrid grid,
                                              int row,
                                              int targetRow,
                                              int leftCell,
                                              int regionWidth,
                                              MetaInfoWriter metaInfoWriter) {
        for (var j = leftCell + regionWidth; j < leftCell + 3; j++) {
            actions.add(new SetBorderStyleAction(j,
                    targetRow,
                    grid.getCell(leftCell + regionWidth - 1, row).getStyle(),
                    metaInfoWriter));
        }
    }

    // Which new property row takes a bottom border depends on the table layout and needs a check in the table editor.
    @SuppressWarnings("java:S1134")
    private static CellStyle makeNewPropStyle(IGrid grid, int col, int row, int regionLeftCell, int regionWidth) {
        var cell = grid.getCell(col, row);
        var newCellStyle = new CellStyle(cell.getStyle());

        var cellStyle = cell.getStyle();
        BorderStyle[] borderStyle = cellStyle != null ? cellStyle.getBorderStyle() : null;

        /* Create new cell style */

        if (borderStyle != null && col == regionLeftCell) {
            // Only left border will be set
            if (borderStyle.length == 4) {
                borderStyle = new BorderStyle[]{BorderStyle.NONE,
                        BorderStyle.NONE,
                        BorderStyle.NONE,
                        borderStyle[3]};
            }
        } else if (borderStyle != null && col - regionLeftCell == regionWidth - 1) {
            // Only right border will be set
            if (borderStyle.length == 4) {
                borderStyle = new BorderStyle[]{BorderStyle.NONE,
                        borderStyle[1],
                        BorderStyle.NONE,
                        BorderStyle.NONE};
                // FIXME add bottom border for expender row (only for last)
            }
        } else {
            borderStyle = new BorderStyle[]{BorderStyle.NONE, BorderStyle.NONE, BorderStyle.NONE, BorderStyle.NONE};
        }

        newCellStyle.setBorderStyle(borderStyle);

        return newCellStyle;
    }

    private static IUndoableGridTableAction resizePropertiesHeader(IGridRegion tableRegion,
                                                                   IGrid grid,
                                                                   MetaInfoWriter metaInfoWriter) {
        var leftCell = tableRegion.getLeft();
        var topCell = tableRegion.getTop();
        var firstPropertyRow = GridRegionUtils.height(grid.getCell(leftCell, topCell).getAbsoluteRegion());

        var propsCount = grid.getCell(leftCell, topCell + firstPropertyRow).getHeight();
        if (propsCount == 1) {
            var propHeaderRegion = grid.getRegionContaining(leftCell, topCell + firstPropertyRow);
            if (propHeaderRegion == null) {
                propHeaderRegion = new GridRegion(topCell + firstPropertyRow,
                        leftCell,
                        topCell + firstPropertyRow,
                        leftCell);
            }
            return new UndoableResizeMergedRegionAction(propHeaderRegion, 1, INSERT, ROWS);
        }
        return new UndoableCompositeAction(
                resizeMergedRegions(grid, firstPropertyRow, 1, ROWS, tableRegion, metaInfoWriter));
    }

    public static boolean tableWithoutPropertySection(String propsHeader) {
        return !PROPERTIES_SECTION_NAME.equals(propsHeader);
    }

    private static List<IUndoableGridTableAction> clearCells(int startColumn,
                                                             int nCols,
                                                             int startRow,
                                                             int nRows,
                                                             IGrid grid,
                                                             MetaInfoWriter metaInfoWriter) {
        var clearActions = new ArrayList<IUndoableGridTableAction>();
        for (var i = startColumn; i < startColumn + nCols; i++) {
            for (var j = startRow; j < startRow + nRows; j++) {
                if (!grid.isPartOfTheMergedRegion(i, j) || grid.isTopLeftCellInMergedRegion(i, j)) {
                    clearActions.add(new UndoableClearAction(i, j, metaInfoWriter));
                }
            }
        }
        return clearActions;
    }

    /**
     * Moves a cell. A cell a merge covers below or right of its top-left cell holds no value of its own, so only its
     * style moves, as it is.
     */
    private static IUndoableGridTableAction shiftCell(int colFrom,
                                                      int rowFrom,
                                                      int colTo,
                                                      int rowTo,
                                                      IGrid grid,
                                                      MetaInfoWriter metaInfoWriter) {

        if (!grid.isPartOfTheMergedRegion(colFrom, rowFrom) || grid.isTopLeftCellInMergedRegion(colFrom, rowFrom)) {
            return new UndoableShiftValueAction(colFrom, rowFrom, colTo, rowTo, metaInfoWriter);
        }

        var style = grid.getCell(colFrom, rowFrom).getStyle();
        return table -> {
            if (style != null) {
                ((IWritableGrid) table.getGrid()).setCellStyle(colTo, rowTo, style);
            }
        };
    }

    private static List<IUndoableGridTableAction> shiftColumns(int startColumn,
                                                               int nCols,
                                                               boolean isInsert,
                                                               IGridRegion region,
                                                               IGrid grid,
                                                               MetaInfoWriter metaInfoWriter) {
        var shiftActions = new ArrayList<IUndoableGridTableAction>();

        // The first step: clear cells that will be lost after shifting columns
        if (isInsert) {
            shiftActions.addAll(clearCells(region.getRight() + 1,
                    nCols,
                    region.getTop(),
                    GridRegionUtils.height(region),
                    grid,
                    metaInfoWriter));
        } else {
            shiftActions.addAll(clearRemovedColumns(startColumn, nCols, region, grid, metaInfoWriter));
        }

        // The second step: shift cells
        int direction;
        int colFromCopy;
        int colToCopy;
        if (isInsert) {// shift columns left
            direction = -1;
            colFromCopy = region.getRight();
        } else {// shift columns right
            direction = 1;
            colFromCopy = startColumn;
        }
        var numColumnsToBeShifted = region.getRight() - startColumn;
        for (var i = 0; i <= numColumnsToBeShifted; i++) {
            colToCopy = colFromCopy - direction * nCols;
            // from bottom to top, it is made for copying non_top_left cells
            // of merged before the topleft cell of merged region
            for (var row = region.getBottom(); row >= region.getTop(); row--) {
                shiftActions.add(shiftCell(colFromCopy, row, colToCopy, row, grid, metaInfoWriter));
            }
            colFromCopy += direction;
        }
        return shiftActions;
    }

    /**
     * Clears the cells of the columns to remove. A merged cell is cleared when it is not wider than the removed
     * columns.
     */
    private static List<IUndoableGridTableAction> clearRemovedColumns(int startColumn,
                                                                      int nCols,
                                                                      IGridRegion region,
                                                                      IGrid grid,
                                                                      MetaInfoWriter metaInfoWriter) {
        var actions = new ArrayList<IUndoableGridTableAction>();
        for (var column = startColumn - nCols; column < startColumn; column++) {
            for (var row = region.getTop(); row <= region.getBottom(); row++) {
                if (!grid.isPartOfTheMergedRegion(column, row) || grid.isTopLeftCellInMergedRegion(column,
                        row) && GridRegionUtils.width(grid.getRegionStartingAt(column, row)) <= nCols) {
                    // Sense of the second check: if it was a merged
                    // cell then it can be removed or resized depending
                    // on count of columns deleted
                    actions.add(new UndoableClearAction(column, row, metaInfoWriter));
                }
            }
        }
        return actions;
    }

    /**
     * @param startRow       number of the row in region to start some manipulations (shifting down or up)
     * @param nRows          number of rows to be moved
     * @param isInsert       do we need to insert rows or to shift it up.
     * @param region         region to work with.
     * @param metaInfoWriter class needed to save meta info modifications
     */
    private static List<IUndoableGridTableAction> shiftRows(int startRow,
                                                            int nRows,
                                                            boolean isInsert,
                                                            IGridRegion region,
                                                            IGrid grid,
                                                            MetaInfoWriter metaInfoWriter) {
        var shiftActions = new ArrayList<IUndoableGridTableAction>();

        // The first step: clear cells that will be lost after shifting rows
        if (isInsert) {
            shiftActions.addAll(clearCells(region
                    .getLeft(), GridRegionUtils.width(region), region.getBottom() + 1, nRows, grid, metaInfoWriter));
        } else {
            shiftActions.addAll(clearRemovedRows(startRow, nRows, region, grid, metaInfoWriter));
        }

        // The second step: shift cells
        int direction;
        int rowFromCopy;
        if (isInsert) {// shift rows down
            direction = -1;
            rowFromCopy = region.getBottom(); // we gets the bottom row from the region, and are
            // going to shift it down.
        } else {// shift rows up
            direction = 1;
            rowFromCopy = startRow; // we gets the startRow and are
            // going to shift it up.
        }
        var numRowsToBeShifted = region.getBottom() - startRow;
        for (var i = 0; i <= numRowsToBeShifted; i++) {
            var rowToCopy = rowFromCopy - direction * nRows; // compute to which row we need to shift.
            // from right to left, it is made for copying non_top_left cells
            // of merged before the topleft cell of merged region
            for (var column = region.getRight(); column >= region.getLeft(); column--) {
                shiftActions.add(shiftCell(column, rowFromCopy, column, rowToCopy, grid, metaInfoWriter));
            }
            rowFromCopy += direction;
        }
        return shiftActions;
    }

    /**
     * Clears the cells of the rows to remove. A merged cell is cleared when it is not higher than the removed rows.
     */
    private static List<IUndoableGridTableAction> clearRemovedRows(int startRow,
                                                                   int nRows,
                                                                   IGridRegion region,
                                                                   IGrid grid,
                                                                   MetaInfoWriter metaInfoWriter) {
        var actions = new ArrayList<IUndoableGridTableAction>();
        for (var row = startRow - nRows; row < startRow; row++) {
            for (var column = region.getLeft(); column <= region.getRight(); column++) {
                if (!grid.isPartOfTheMergedRegion(column, row) || grid.isTopLeftCellInMergedRegion(column,
                        row) && GridRegionUtils.height(grid.getRegionStartingAt(column, row)) <= nRows) {
                    // Sense of the second check: if it was a merged
                    // cell then it can be removed or resized depending
                    // on count of rows deleted
                    actions.add(new UndoableClearAction(column, row, metaInfoWriter));
                }
            }
        }
        return actions;
    }

    /**
     * Takes a block of columns away from the table and moves the columns to the right of it into its place.
     *
     * <p>Every merge of the table loses exactly the columns of the block it covers, see
     * {@link #shrinkMergedRegions}.
     */
    public static IUndoableGridTableAction removeColumns(int nCols,
                                                         int startColumn,
                                                         IGridRegion region,
                                                         IGrid grid,
                                                         MetaInfoWriter metaInfoWriter) {
        return table -> {
            // Which cells move and which are cleared is decided from the merges, so they are fitted first.
            shrinkMergedRegions(table, startColumn, nCols, COLUMNS, region, metaInfoWriter);
            var firstToMove = region.getLeft() + startColumn + nCols;
            var h = GridRegionUtils.height(region);
            new UndoableCompositeAction(shiftColumns(firstToMove, nCols, REMOVE, region, grid, metaInfoWriter))
                    .doAction(table);
            // The columns left behind are cleared once the merges have moved off them, so no cell of one stays.
            new UndoableCompositeAction(
                    clearCells(region.getRight() + 1 - nCols, nCols, region.getTop(), h, grid, metaInfoWriter))
                    .doAction(table);
            moveReferences(new CellMove.Shift(region, Axis.COLUMNS, firstToMove, -nCols)).doAction(table);
        };
    }

    /**
     * Takes a block of rows away from the table and moves the rows below it up into its place.
     *
     * <p>Every merge of the table loses exactly the rows of the block it covers, see {@link #shrinkMergedRegions}.
     */
    public static IUndoableGridTableAction removeRows(int nRows,
                                                      int startRow,
                                                      IGridRegion region,
                                                      IGrid grid,
                                                      MetaInfoWriter metaInfoWriter) {
        return table -> {
            // Which cells move and which are cleared is decided from the merges, so they are fitted first.
            shrinkMergedRegions(table, startRow, nRows, ROWS, region, metaInfoWriter);
            var w = GridRegionUtils.width(region);
            var firstToMove = region.getTop() + startRow + nRows;
            new UndoableCompositeAction(shiftRows(firstToMove, nRows, REMOVE, region, grid, metaInfoWriter))
                    .doAction(table);
            // The rows left behind are cleared once the merges have moved off them, so no cell of one stays.
            new UndoableCompositeAction(
                    clearCells(region.getLeft(), w, region.getBottom() + 1 - nRows, nRows, grid, metaInfoWriter))
                    .doAction(table);
            moveReferences(new CellMove.Shift(region, Axis.ROWS, firstToMove, -nRows)).doAction(table);
        };
    }

    /**
     * Fits the merges of the table to a block of lines about to be taken away.
     *
     * <p>A merge loses exactly the lines of the block it covers, and one that survives keeps its value:
     * <ul>
     *   <li>a merge inside the block goes away with it, value included;
     *   <li>a merge starting before the block gets shorter by the lines of the block it covers;
     *   <li>a merge starting inside the block and reaching past it is moved onto its first line after the block,
     *   value included, where the lines below the block carry it into place.
     * </ul>
     *
     * <p>A merge left one cell big stops being a merge. A merge clear of the block is left as it is.
     *
     * @param firstRowOrColumn the first line taken away, counted from the table's own first line
     * @param count            how many lines are taken away
     * @param isColumns        whether the lines are columns rather than rows
     */
    private static void shrinkMergedRegions(IGridTable table,
                                            int firstRowOrColumn,
                                            int count,
                                            boolean isColumns,
                                            IGridRegion regionOfTable,
                                            MetaInfoWriter metaInfoWriter) {
        var first = (isColumns ? regionOfTable.getLeft() : regionOfTable.getTop()) + firstRowOrColumn;
        var last = first + count - 1;
        for (var merged : mergesStartingIn(table.getGrid(), regionOfTable)) {
            fitMerge(table, merged, first, last, isColumns, metaInfoWriter);
        }
    }

    /** The merges whose top-left cell lies in the region, collected before any of them changes. */
    private static List<IGridRegion> mergesStartingIn(IGrid grid, IGridRegion region) {
        return IntStream.range(0, grid.getNumberOfMergedRegions())
                .mapToObj(grid::getMergedRegion)
                .filter(merged -> GridRegionUtils.contains(region, merged.getLeft(), merged.getTop()))
                .toList();
    }

    /** Fits one merge to the lines from {@code first} to {@code last} about to be taken away. */
    private static void fitMerge(IGridTable table,
                                 IGridRegion merged,
                                 int first,
                                 int last,
                                 boolean isColumns,
                                 MetaInfoWriter metaInfoWriter) {
        var grid = (IWritableGrid) table.getGrid();
        var start = isColumns ? merged.getLeft() : merged.getTop();
        var end = isColumns ? merged.getRight() : merged.getBottom();
        if (start < first && end >= first) {
            var covered = Math.min(end, last) - first + 1;
            grid.removeMergedRegion(merged);
            mergeIfWider(grid, alongLines(merged, start, end - covered, isColumns));
        } else if (start >= first && start <= last) {
            grid.removeMergedRegion(merged);
            if (end > last) {
                moveMergeOrigin(merged, last + 1, isColumns, metaInfoWriter).doAction(table);
                mergeIfWider(grid, alongLines(merged, last + 1, end, isColumns));
            }
        }
    }

    /** The same merge spanning the lines from {@code start} to {@code end} along the axis lines are taken from. */
    private static IGridRegion alongLines(IGridRegion merged, int start, int end, boolean isColumns) {
        return isColumns
                ? new GridRegion(merged.getTop(), start, merged.getBottom(), end)
                : new GridRegion(start, merged.getLeft(), end, merged.getRight());
    }

    /** Moves the value of a merge from its top-left cell to the given line, the merge itself already undone. */
    private static AUndoableCellAction moveMergeOrigin(IGridRegion merged,
                                                       int line,
                                                       boolean isColumns,
                                                       MetaInfoWriter metaInfoWriter) {
        return isColumns
                ? new UndoableShiftValueAction(merged.getLeft(), merged.getTop(), line, merged.getTop(), metaInfoWriter)
                : new UndoableShiftValueAction(merged.getLeft(), merged.getTop(), merged.getLeft(), line, metaInfoWriter);
    }

    /**
     * Points the Excel formulas of the workbook at where the cells of the table move, once all of them are moved.
     */
    private static IUndoableGridTableAction moveReferences(CellMove move) {
        return table -> ((IWritableGrid) table.getGrid()).moveReferences(move);
    }

    /** Merges the region unless it is a single cell. */
    private static void mergeIfWider(IWritableGrid grid, IGridRegion region) {
        if (GridRegionUtils.width(region) > 1 || GridRegionUtils.height(region) > 1) {
            grid.addMergedRegion(region);
        }
    }
}
