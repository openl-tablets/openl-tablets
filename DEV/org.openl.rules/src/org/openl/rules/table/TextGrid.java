package org.openl.rules.table;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import org.openl.util.StringUtils;

/**
 * A grid whose cells hold texts and nothing else: no number or date of another type, no formula and no formatting.
 *
 * @author Yury Molchan
 */
@NullMarked
public abstract class TextGrid extends AGrid {

    /** The texts of the cells by row. A row ends at its last cell. The last cell can have no text. */
    protected final List<List<@Nullable String>> rows = new ArrayList<>();

    /**
     * Returns the text a cell holds itself.
     *
     * @return the text, or {@code null} for a blank cell and for a cell a merged range covers
     */
    protected @Nullable String valueAt(int column, int row) {
        return row < rows.size() && column < rows.get(row).size() ? rows.get(row).get(column) : null;
    }

    /**
     * Writes the text of a cell, adding the rows and the blank cells before it that the grid does not have yet.
     *
     * @param text the text, or {@code null} to empty the cell
     */
    protected final void setText(int column, int row, @Nullable String text) {
        while (rows.size() <= row) {
            rows.add(new ArrayList<>());
        }
        var cells = rows.get(row);
        if (cells.size() > column) {
            cells.set(column, text);
        } else {
            cells.addAll(Collections.nCopies(column - cells.size(), null));
            cells.add(text);
        }
    }

    @Override
    public int getMaxRowIndex() {
        return rows.size() - 1;
    }

    @Override
    public ICell getCell(int column, int row) {
        return new TextCell(column, row, this);
    }

    @Override
    public boolean isEmpty(int col, int row) {
        return StringUtils.isBlank(valueAt(col, row));
    }

    @Override
    public int getMinColumnIndex(int row) {
        return 0;
    }

    @Override
    public int getMinRowIndex() {
        return 0;
    }
}
