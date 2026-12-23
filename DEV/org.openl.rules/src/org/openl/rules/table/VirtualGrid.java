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

    public void addMergedRegion(IGridRegion region) {
        merges.add(region);
    }

    /**
     * Returns the index of the last cell written in a row, or {@code -1} for a row nothing was written into.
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
