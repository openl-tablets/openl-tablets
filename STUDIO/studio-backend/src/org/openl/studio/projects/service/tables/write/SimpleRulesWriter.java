package org.openl.studio.projects.service.tables.write;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;

import org.openl.rules.lang.xls.IXlsTableNames;
import org.openl.rules.lang.xls.types.meta.MetaInfoWriter;
import org.openl.rules.table.GridRegion;
import org.openl.rules.table.GridRegionUtils;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.IOpenLTable;
import org.openl.rules.table.LogicalTableHelper;
import org.openl.studio.projects.model.tables.ARuleHeaderView;
import org.openl.studio.projects.model.tables.SimpleRulesAppend;
import org.openl.studio.projects.model.tables.SimpleRulesView;
import org.openl.studio.projects.service.tables.read.SimpleRulesTableReader;
import org.openl.util.CollectionUtils;

/**
 * Writes {@link SimpleRulesView} model to {@code SimpleRules} table.
 *
 * @author Vladyslav Pikus
 */
class SimpleRulesWriter extends ExecutableTableWriter<SimpleRulesView> {

    public SimpleRulesWriter(IOpenLTable table) {
        super(table);
    }

    public SimpleRulesWriter(IGridTable gridTable, MetaInfoWriter metaInfoWriter) {
        super(gridTable, metaInfoWriter);
    }

    @Override
    protected void mergeHeaderCells(SimpleRulesView tableView) {
        if (!isUpdateMode()) {
            var latestCol = tableView.headers.size() - 1;
            if (CollectionUtils.isNotEmpty(tableView.properties)) {
                latestCol = NUMBER_PROPERTIES_COLUMNS - 1;
            }
            var gridTable = getGridTable();
            var mergeTitleRegion = new GridRegion(0, 0, 0, latestCol);
            applyMergeRegions(gridTable, List.of(mergeTitleRegion));
        }
    }

    @Override
    protected void updateBusinessBody(SimpleRulesView tableView) {
        var tableBody = getGridTable(IXlsTableNames.VIEW_BUSINESS);
        var starts = columnStarts(tableBody, tableView.headers.size());
        writeConditionHeaders(tableBody, tableView, starts);
        var firstRule = titleRows(tableBody);
        if (isUpdateMode()) {
            unmergeSplitValues(tableBody, firstRule, tableView.rules, valueColumns(tableView, starts));
        }
        var row = firstRule;
        for (var rule : tableView.rules) {
            writeRule(tableBody, row++, tableView.headers, rule, starts);
        }

        if (isUpdateMode()) {
            // clean up removed columns
            removeColumnsFrom(tableBody, starts[tableView.headers.size()]);

            // clean up removed rows
            removeRowsFrom(tableBody, row);
        }
    }

    /** The value of a rule each column of the body is written with, by the column. */
    private static Map<Integer, Function<Map<String, Object>, @Nullable Object>> valueColumns(SimpleRulesView tableView,
                                                                                            int[] starts) {
        var columns = new HashMap<Integer, Function<Map<String, Object>, @Nullable Object>>();
        for (var col = 0; col < tableView.headers.size(); col++) {
            var title = tableView.headers.get(col).title;
            columns.put(starts[col], rule -> rule.get(title));
        }
        return columns;
    }

    private void writeConditionHeaders(IGridTable tableBody, SimpleRulesView tableView, int[] starts) {
        var col = 0;
        for (var arg : tableView.headers) {
            createOrUpdateCell(tableBody, buildCellKey(starts[col], 0), arg.title);
            col++;
        }
    }

    /**
     * The cell of the sheet each column of the rules starts at, and past the last one the cell the columns end at.
     *
     * <p>A column titled over several cells of the sheet takes them all, and its values are written into the first of
     * them, where they are read. A column the table does not title yet takes one cell.
     */
    private int[] columnStarts(IGridTable tableBody, int columns) {
        var titles = isUpdateMode() ? LogicalTableHelper.logicalTable(tableBody.getRow(0)) : null;
        var titled = titles == null ? 0 : titles.getWidth();
        var starts = new int[columns + 1];
        for (var col = 0; col < columns; col++) {
            starts[col + 1] = starts[col] + (col < titled ? titles.getColumnWidth(col) : 1);
        }
        return starts;
    }

    public void append(SimpleRulesAppend tableAppend) {
        requireUpdateModeToAppend();
        editing(() -> {
            var tableBody = getGridTable(IXlsTableNames.VIEW_BUSINESS);
            var headers = SimpleRulesTableReader
                    .getConditionHeaders(LogicalTableHelper.logicalTable(tableBody.getRow(0)));
            var starts = columnStarts(tableBody, headers.size());
            var row = GridRegionUtils.height(tableBody.getRegion());
            for (var rule : tableAppend.getRules()) {
                writeRule(tableBody, row++, headers, rule, starts);
            }
        });
    }

    /** Writes the values of a rule into a row of the body, one column for each header. */
    private void writeRule(IGridTable tableBody, int row, List<? extends ARuleHeaderView> headers,
                           Map<String, Object> rule, int[] starts) {
        var col = 0;
        for (var header : headers) {
            createOrUpdateCell(tableBody, buildCellKey(starts[col++], row), rule.get(header.title));
        }
    }

    @Override
    protected String getBusinessTableType(SimpleRulesView tableView) {
        var type = SimpleRulesView.TABLE_TYPE;
        return Boolean.TRUE.equals(tableView.collect) ? type + " " + IXlsTableNames.COLLECT : type;
    }
}
