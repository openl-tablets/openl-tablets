package org.openl.studio.projects.service.tables.write;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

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
            unmergeSplitValues(tableBody, tableView, starts, firstRule);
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

    /**
     * Unmerges a value merged over several rules when the written rules give them different values, so that each rule
     * keeps its own. A value merged over rules that keep one value stays merged.
     */
    private void unmergeSplitValues(IGridTable tableBody, SimpleRulesView tableView, int[] starts, int firstRule) {
        var grid = tableBody.getGrid();
        var table = tableBody.getRegion();
        var height = GridRegionUtils.height(table);
        for (var col = 0; col < tableView.headers.size(); col++) {
            var title = tableView.headers.get(col).title;
            var row = firstRule;
            while (row < height) {
                var merged = grid.getRegionContaining(table.getLeft() + starts[col], table.getTop() + row);
                var rows = merged == null ? 1 : GridRegionUtils.height(merged);
                if (rows > 1 && !sameValue(tableView.rules, title, row - firstRule, rows)) {
                    removeMergedRegions(tableBody, merged);
                }
                row += rows;
            }
        }
    }

    /**
     * Whether the rules from the first one on give the column one value, a missing rule giving none. A list of values
     * is compared value by value.
     */
    private static boolean sameValue(List<? extends Map<String, Object>> rules, String title, int first, int count) {
        var value = valueOf(rules, title, first);
        return IntStream.range(first + 1, first + count)
                .allMatch(i -> TableWriter.sameValue(valueOf(rules, title, i), value));
    }

    private static @Nullable Object valueOf(List<? extends Map<String, Object>> rules, String title, int index) {
        return index < rules.size() ? rules.get(index).get(title) : null;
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
