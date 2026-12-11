package org.openl.studio.projects.service.tables.write;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.IntStream;

import org.openl.rules.lang.xls.IXlsTableNames;
import org.openl.rules.lang.xls.types.meta.MetaInfoWriter;
import org.openl.rules.table.GridRegionUtils;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.IOpenLTable;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.projects.model.tables.SpreadsheetAppend;
import org.openl.studio.projects.model.tables.SpreadsheetCellView;
import org.openl.studio.projects.model.tables.SpreadsheetRowView;
import org.openl.studio.projects.model.tables.SpreadsheetView;

/**
 * Writes {@link SpreadsheetView} model to legacy {@code Spreadsheet} table.
 *
 * @author Vladyslav Pikus
 */
class SpreadsheetTableWriter extends ExecutableTableWriter<SpreadsheetView> {

    private static final int ROW_HEADER_COL_IDX = 0;
    private static final int FIRST_DATA_COL_IDX = 1;

    public SpreadsheetTableWriter(IOpenLTable table) {
        super(table);
    }

    public SpreadsheetTableWriter(IGridTable gridTable, MetaInfoWriter metaInfoWriter) {
        super(gridTable, metaInfoWriter);
    }

    @Override
    protected void mergeHeaderCells(SpreadsheetView tableView) {
        mergeTitle(tableView, tableView.columns.size() + 1);
    }


    /**
     * Writes business body of Spreadsheet table, which has the following structure:
     * <table>
     *   <tr>
     *     <td></td> <td> Col Header 1</td> <td> Col Header 2</td>
     *   </tr>
     *   <tr>
     *     <td> Row Header 1 </td> <td> value 11</td><td> value 12</td>
     *   </tr>
     *   <tr>
     *     <td> Row Header 2 </td> <td> value 21</td><td> value 22</td>
     *   </tr>
     * </table>
     *
     * @param tableView the spreadsheet view model
     */
    @Override
    protected void updateBusinessBody(SpreadsheetView tableView) {
        requireCellsFor(tableView);
        var tableBody = getGridTable(IXlsTableNames.VIEW_BUSINESS);

        final var headerRowIndex = 0;
        final var firstStepRowIndex = headerRowIndex + 1;

        // Step 1. Write column names and types
        for (var colNum = 0; colNum < tableView.columns.size(); colNum++) {
            var column = tableView.columns.get(colNum);
            var value = SimpleSpreadsheetTableWriter.createStep(column.name, column.type);
            createOrUpdateCell(tableBody, buildCellKey(colNum + FIRST_DATA_COL_IDX, headerRowIndex), value);
        }
        // Step 2. Write row names and types
        for (var rowNum = 0; rowNum < tableView.rows.size(); rowNum++) {
            var row = tableView.rows.get(rowNum);
            var value = SimpleSpreadsheetTableWriter.createStep(row.name, row.type);
            createOrUpdateCell(tableBody, buildCellKey(ROW_HEADER_COL_IDX, rowNum + firstStepRowIndex), value);
        }
        // Step 3. Write cell values
        for (var row = 0; row < tableView.rows.size(); row++) {
            for (var col = 0; col < tableView.columns.size(); col++) {
                var cellValue = tableView.cells[row][col];
                createOrUpdateCell(tableBody, buildCellKey(col + FIRST_DATA_COL_IDX, row + firstStepRowIndex), cellValue.value);
            }
        }
        if (isUpdateMode()) {
            // clean up removed columns and steps
            removeColumnsFrom(tableBody, tableView.columns.size() + FIRST_DATA_COL_IDX);
            removeRowsFrom(tableBody, tableView.rows.size() + firstStepRowIndex);
        }
    }

    /**
     * Verifies before anything is written that the cells hold a row for each step and a cell for each column.
     *
     * @throws BadRequestException if a row of cells or a cell is left out
     */
    private static void requireCellsFor(SpreadsheetView tableView) {
        var cells = tableView.cells;
        var columns = tableView.columns.size();
        var steps = tableView.rows.size();
        var given = steps == 0 || cells != null && cells.length >= steps && IntStream.range(0, steps)
                .mapToObj(step -> cells[step])
                .allMatch(row -> row != null && row.length >= columns
                        && Arrays.stream(row, 0, columns).allMatch(Objects::nonNull));
        if (!given) {
            throw new BadRequestException("spreadsheet.cells.mismatch.message");
        }
    }

    /**
     * Appends new rows to the bottom of the Spreadsheet table without touching its header.
     * <p>
     * Each appended row carries its own row header (name and optional type) in the first column and its cell values
     * across the existing columns. The column header row stays unchanged.
     *
     * @param appendTable rows and their cells to append
     */
    public void append(SpreadsheetAppend appendTable) {
        requireUpdateModeToAppend();
        var rows = appendTable.getRows();
        var cells = appendTable.getCells();
        validateAppend(rows, cells);
        editing(() -> {
            var tableBody = getGridTable(IXlsTableNames.VIEW_BUSINESS);
            var rowId = GridRegionUtils.height(tableBody.getRegion());
            for (var i = 0; i < rows.size(); i++) {
                appendRow(tableBody, rowId + i, rows.get(i), cells[i]);
            }
        });
    }

    /**
     * Verifies the request before editing: the number of rows must match the number of cell rows, and an appended row
     * must not be wider than the spreadsheet's data columns (appending must not add columns).
     */
    private void validateAppend(List<SpreadsheetRowView> rows, SpreadsheetCellView[][] cells) {
        if (rows == null || cells == null || rows.size() != cells.length) {
            throw new BadRequestException("spreadsheet.append.rows.cells.mismatch.message");
        }
        // The first column holds the row headers; the remaining columns hold the cell values.
        var dataColumns = getGridTable(IXlsTableNames.VIEW_BUSINESS).getWidth() - FIRST_DATA_COL_IDX;
        for (var i = 0; i < rows.size(); i++) {
            var cellRow = cells[i];
            // A cell value may be null (an empty cell), but a missing row or cell object cannot be written.
            if (rows.get(i) == null || cellRow == null || Arrays.stream(cellRow).anyMatch(Objects::isNull)) {
                throw new BadRequestException("spreadsheet.append.empty.message");
            }
            requireColumnsWithinTable(cellRow.length, dataColumns);
        }
    }

    private void appendRow(IGridTable tableBody, int rowId, SpreadsheetRowView row, SpreadsheetCellView[] cells) {
        var rowHeader = SimpleSpreadsheetTableWriter.createStep(row.name, row.type);
        createOrUpdateCell(tableBody, buildCellKey(ROW_HEADER_COL_IDX, rowId), rowHeader);
        for (var col = 0; col < cells.length; col++) {
            createOrUpdateCell(tableBody, buildCellKey(col + FIRST_DATA_COL_IDX, rowId), cells[col].value);
        }
    }
}
