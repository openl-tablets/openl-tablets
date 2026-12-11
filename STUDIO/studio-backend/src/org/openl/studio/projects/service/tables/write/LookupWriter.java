package org.openl.studio.projects.service.tables.write;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.openl.rules.lang.xls.IXlsTableNames;
import org.openl.rules.lang.xls.types.meta.MetaInfoWriter;
import org.openl.rules.table.GridRegion;
import org.openl.rules.table.GridRegionUtils;
import org.openl.rules.table.IGridRegion;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.IOpenLTable;
import org.openl.rules.table.LogicalTableHelper;
import org.openl.studio.projects.model.tables.LookupAppend;
import org.openl.studio.projects.model.tables.LookupHeaderView;
import org.openl.studio.projects.model.tables.LookupView;
import org.openl.studio.projects.service.tables.read.LookupTableReader;

/**
 * Writes {@link LookupView} model to {@code SmartLookup} or {@code SimpleLookup} table.
 *
 * @author Vladyslav Pikus
 */
class LookupWriter extends ExecutableTableWriter<LookupView> {

    public LookupWriter(IOpenLTable table) {
        super(table);
    }

    public LookupWriter(IGridTable gridTable, MetaInfoWriter metaInfoWriter) {
        super(gridTable, metaInfoWriter);
    }

    @Override
    protected void mergeHeaderCells(LookupView tableView) {
        mergeTitle(tableView, tableView.getHeaderWidth());
    }

    @Override
    protected void updateBusinessBody(LookupView tableView) {
        var tableBody = getGridTable(IXlsTableNames.VIEW_BUSINESS);
        var titleRows = titleRows(tableBody);
        // A title merged down more rows than the headers take keeps them: the rows are read under them
        var headerRows = Math.max(LookupHeaderView.getHeaderDepth(tableView.headers), titleRows);
        if (isUpdateMode()) {
            // The titles are merged anew as the headers lay them: a merge they no longer have would hide a title
            var body = tableBody.getRegion();
            removeMergedRegions(tableBody,
                    new GridRegion(body.getTop(), body.getLeft(), body.getTop() + titleRows - 1, body.getRight()));
        }
        var colMax = writeSubHeader(tableBody, tableView.headers, 0, 0, headerRows);

        var rowNum = writeRows(tableBody, tableView.headers, tableView.rows, headerRows);

        if (isUpdateMode()) {
            // clean up removed columns
            removeColumnsFrom(tableBody, colMax);

            // clean up removed rows
            removeRowsFrom(tableBody, rowNum);
        }
    }

    /**
     * Writes rows of data to the table body.
     *
     * @param tableBody the grid table body
     * @param headers the column headers
     * @param rows the data rows to write
     * @param startRow the starting row number
     */
    private int writeRows(IGridTable tableBody,
                           List<LookupHeaderView> headers,
                           List<LinkedHashMap<String, Object>> rows,
                           int startRow) {
        var rowNum = startRow;
        for (var row : rows) {
            var col = 0;
            for (var header : headers) {
                var values = extractValues(header, row);
                for (var cellValue : values) {
                    createOrUpdateCell(tableBody, buildCellKey(col++, rowNum), cellValue);
                }
            }
            rowNum++;
        }
        return rowNum;
    }

    /**
     * The values of a row under a header, one for each column the header takes. A group the row leaves out, or gives
     * no values of its own to, leaves its columns empty.
     */
    private Object[] extractValues(LookupHeaderView header, Map<?, ?> row) {
        Object[] values = new Object[header.getWidth()];
        if (header.children.isEmpty()) {
            values[0] = row.get(header.title);
        } else {
            var index = 0;
            var subRow = row.get(header.title) instanceof Map<?, ?> group ? group : Map.of();
            for (var child : header.children) {
                var childValues = extractValues(child, subRow);
                System.arraycopy(childValues, 0, values, index, childValues.length);
                index += childValues.length;
            }
        }
        return values;
    }

    /**
     * Writes the titles of the headers from a row down, and answers the column after the last one.
     *
     * @param height how many rows the titles take: a title without headers under it is merged down them all
     */
    private int writeSubHeader(IGridTable tableBody, List<LookupHeaderView> headers, int fromCol, int fromRow,
                               int height) {
        var col = fromCol;
        var mergeRegions = new ArrayList<IGridRegion>();
        for (var header : headers) {
            var width = header.getWidth();
            var left = col;
            var right = left + width - 1;
            for (var c = left; c <= right; c++) {
                createOrUpdateCell(tableBody, buildCellKey(c, fromRow), header.title);
            }
            if (!header.children.isEmpty()) {
                writeSubHeader(tableBody, header.children, left, fromRow + 1, height - 1);
            }
            int bottom = header.children.isEmpty()
                    ? fromRow + height - 1 // merge vertically only if no children
                    : fromRow;
            if (left < right || fromRow < bottom) {
                var mergeCondition = new GridRegion(fromRow, left, bottom, right);
                mergeRegions.add(mergeCondition);
            }
            col = right + 1;
        }
        applyMergeRegions(tableBody, mergeRegions);
        return col;
    }

    public void append(LookupAppend tableAppend) {
        requireUpdateModeToAppend();
        editing(() -> {
            var tableBody = getGridTable(IXlsTableNames.VIEW_BUSINESS);
            var headerTable = LogicalTableHelper.logicalTable(tableBody.getRow(0));
            var headers = LookupTableReader.buildHeaders(headerTable);

            // Find the starting row for appending (after header rows and existing data)
            var rowNum = GridRegionUtils.height(tableBody.getRegion());

            // Append new rows using shared logic
            writeRows(tableBody, headers, tableAppend.getRows(), rowNum);
        });
    }

    @Override
    protected String getBusinessTableType(LookupView tableView) {
        var type = tableView.tableType;
        return Boolean.TRUE.equals(tableView.collect) ? type + " " + IXlsTableNames.COLLECT : type;
    }
}
