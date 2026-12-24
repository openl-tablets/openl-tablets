package org.openl.rules.xls.merge.diff;

/**
 * Difference result of the same workbook
 *
 * @param sheetDiffResult   the differences of the sheets
 * @param paletteDiffResult the differences of the colour palette
 * @author Vladyslav Pikus
 */
public record WorkbookDiffResult(SheetDiffResult sheetDiffResult, HSSFPaletteDiffResult paletteDiffResult) {

    public boolean hasConflicts() {
        return sheetDiffResult.hasConflicts() || paletteDiffResult.hasConflicts();
    }

    public boolean hasChangesToMerge() {
        return sheetDiffResult.hasChangesToMerge() || paletteDiffResult.hasChangesToMerge();
    }

}
