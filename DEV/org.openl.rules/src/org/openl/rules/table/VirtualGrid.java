package org.openl.rules.table;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import org.openl.rules.lang.xls.XlsHelper;

/**
 * A grid kept in memory alone, for the cells the engine writes itself, such as the header rows a Smart or a Simple
 * rules table does not have.
 *
 * <p>It belongs to no file, so its address is not one of a workbook, and it only holds texts and merged ranges: a
 * workbook made for a few header cells takes a hundred kilobytes.
 *
 * @author Yury Molchan
 */
@NullMarked
public final class VirtualGrid extends TextGrid {

    /** A grid without texts and without merged ranges. All its cells are blank. */
    static final IGrid EMPTY = new VirtualGrid();

    private final List<IGridRegion> merges = new ArrayList<>();

    /**
     * Writes a value into a cell as its text: the name of an enum constant, the text of any other value.
     *
     * @param value the value, or {@code null} to empty the cell
     */
    public void setCellValue(int column, int row, @Nullable Object value) {
        setText(column,
                row,
                value == null ? null : value instanceof Enum<?> constant ? constant.name() : value.toString());
    }

    /**
     * Merges a range of cells.
     *
     * <p>Each row of the range continues at least to the last column of the range. Only the first cell of the range
     * has a text.
     */
    public void addMergedRegion(IGridRegion region) {
        merges.add(region);
        var lastColumn = region.getRight();
        for (var row = region.getTop(); row <= region.getBottom(); row++) {
            setText(lastColumn, row, valueAt(lastColumn, row));
        }
    }

    /**
     * Returns the index of the last cell of a row, or {@code -1} for a row without cells.
     *
     * <p>The last cell has a text, or it is a part of a merged range.
     */
    @Override
    public int getMaxColumnIndex(int row) {
        return row < rows.size() ? rows.get(row).size() - 1 : -1;
    }

    @Override
    public IGridRegion getMergedRegion(int i) {
        return merges.get(i);
    }

    @Override
    public int getNumberOfMergedRegions() {
        return merges.size();
    }

    @Override
    public String getUri() {
        return XlsHelper.VIRTUAL_WORKBOOK_URI_PREFIX + System.identityHashCode(this);
    }
}
