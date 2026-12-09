package org.openl.rules.lang.xls.load;

import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.Workbook;

import org.openl.rules.lang.xls.SpreadsheetConstants;
import org.openl.source.IOpenSourceCodeModule;

/**
 * Lazily loads workbook only when it's needed but never unloads it.
 *
 * <p>The file is read under this object's lock, so callers asking for the workbook first at the same time read it
 * once and are all answered with the same workbook.
 */
@RequiredArgsConstructor
public class GreedyLazyWorkbookLoader implements WorkbookLoader {

    private final IOpenSourceCodeModule fileSource;

    private Workbook workbook;
    private SpreadsheetConstants spreadsheetConstants;

    @Override
    public synchronized Workbook getWorkbook() {
        if (workbook == null) {
            workbook = WorkbookLoadUtils.loadWorkbook(fileSource);
        }

        return workbook;
    }

    @Override
    public SheetLoader getSheetLoader(int sheetIndex) {
        return new LazySheetLoader(this, sheetIndex);
    }

    @Override
    public void setCanUnload(boolean canUnload) {
        // A greedy loader keeps the workbook loaded.
    }

    /**
     * Has no effect: this implementation never unloads the workbook, so a change it holds cannot be lost.
     */
    @Override
    public void setModified(boolean modified) {
        // nothing to do
    }

    @Override
    public int getNumberOfSheets() {
        return getWorkbook().getNumberOfSheets();
    }

    @Override
    public synchronized SpreadsheetConstants getSpreadsheetConstants() {
        if (spreadsheetConstants == null) {
            spreadsheetConstants = new SpreadsheetConstants(getWorkbook().getSpreadsheetVersion());
        }
        return spreadsheetConstants;
    }
}
