package org.openl.rules.lang.xls.load;

import org.apache.poi.ss.usermodel.Workbook;

import org.openl.rules.lang.xls.SpreadsheetConstants;

/**
 * Provides access to the Workbook.
 */
public interface WorkbookLoader {
    /**
     * Get the workbook. Depending on implementation and {@link #setCanUnload(boolean)} state, when this method is
     * repeatedly called, it can (but mustn't) return different instances of workbook java object.
     *
     * @return loaded workbook
     */
    Workbook getWorkbook();

    /**
     * Get the sheet accessor
     *
     * @param sheetIndex the sheet index in the workbook
     * @return object that provides access to the specified sheet of current workbook
     */
    SheetLoader getSheetLoader(int sheetIndex);

    /**
     * Get number of sheets in current workbook.
     *
     * @return the number of sheets in current workbook
     */
    int getNumberOfSheets();

    /**
     * Set the flag that this workbook can or cannot be unloaded. If workbook cannot be unloaded (for example when we
     * edit the workbook) internal implementation should always keep strong reference to workbook and
     * {@link #getWorkbook()} always returns the same Workbook instance. A workbook that can be unloaded may be
     * dropped, for example when there is not enough memory, so {@link #getWorkbook()} may return another instance.
     *
     * @param canUnload the flag that this workbook can or cannot be unloaded
     */
    void setCanUnload(boolean canUnload);

    /**
     * Tell whether the workbook in memory holds changes the file it was read from does not have yet.
     *
     * <p>A modified workbook is never unloaded. Dropping it would throw the changes away and read the file back in
     * their place, and the save that follows would write that file over itself.
     *
     * <p>Set by a write that changes the workbook, and cleared once the workbook is saved.
     *
     * @param modified whether the workbook differs from the file it was read from
     */
    void setModified(boolean modified);

    SpreadsheetConstants getSpreadsheetConstants();
}
