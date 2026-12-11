package org.openl.studio.projects.service.tables.write;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import org.openl.rules.lang.xls.IXlsTableNames;
import org.openl.rules.lang.xls.types.meta.MetaInfoWriter;
import org.openl.rules.table.GridRegion;
import org.openl.rules.table.GridRegionUtils;
import org.openl.rules.table.IGridRegion;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.IOpenLTable;
import org.openl.rules.table.LogicalTableHelper;
import org.openl.studio.projects.model.tables.SmartRulesAppend;
import org.openl.studio.projects.model.tables.SmartRulesHeaderView;
import org.openl.studio.projects.model.tables.SmartRulesView;
import org.openl.studio.projects.service.tables.read.SmartRulesTableReader;

/**
 * Writes {@link SmartRulesView} model to {@code SmartRules} table.
 *
 * @author Vladyslav Pikus
 */
class SmartRulesWriter extends ExecutableTableWriter<SmartRulesView> {

    public SmartRulesWriter(IOpenLTable table) {
        super(table);
    }

    public SmartRulesWriter(IGridTable gridTable, MetaInfoWriter metaInfoWriter) {
        super(gridTable, metaInfoWriter);
    }

    @Override
    protected void mergeHeaderCells(SmartRulesView tableView) {
        mergeTitle(tableView, tableView.headers.stream().mapToInt(h -> Math.max(h.width, 1)).sum());
    }

    @Override
    protected void updateBusinessBody(SmartRulesView tableView) {
        var tableBody = getGridTable(IXlsTableNames.VIEW_BUSINESS);
        var width = writeConditionHeaders(tableBody, tableView);
        var row = titleRows(tableBody);
        if (isUpdateMode()) {
            unmergeSplitValues(tableBody, row, tableView.rules, valueColumns(tableView.headers));
        }
        for (var rule : tableView.rules) {
            writeRule(tableBody, row++, tableView.headers, rule);
        }

        if (isUpdateMode()) {
            // clean up removed columns
            removeColumnsFrom(tableBody, width);

            // clean up removed rows
            removeRowsFrom(tableBody, row);
        }
    }

    /**
     * Writes the values of a rule into a row of the body: one column for each header, two for a range, its minimum
     * and its maximum.
     */
    private void writeRule(IGridTable tableBody, int row, List<SmartRulesHeaderView> headers,
                           Map<String, Object> rule) {
        var col = 0;
        for (var header : headers) {
            var value = rule.get(header.title);
            if (header.width == 2) {
                var range = rangeOf(value);
                createOrUpdateCell(tableBody, buildCellKey(col++, row),
                        range.get(SmartRulesTableReader.RANGE_RULE_MIN));
                createOrUpdateCell(tableBody, buildCellKey(col++, row),
                        range.get(SmartRulesTableReader.RANGE_RULE_MAX));
            } else {
                createOrUpdateCell(tableBody, buildCellKey(col++, row), value);
            }
        }
    }

    /** The minimum and the maximum of a range value, or none for a value that is not a range. */
    private static Map<?, ?> rangeOf(@Nullable Object value) {
        return value instanceof Map<?, ?> map ? map : Map.of();
    }

    /**
     * The value of a rule each column of the body is written with, by the column: one column for each header, two for
     * a range, its minimum and its maximum.
     */
    private static Map<Integer, Function<Map<String, Object>, @Nullable Object>> valueColumns(
            List<SmartRulesHeaderView> headers) {
        var columns = new HashMap<Integer, Function<Map<String, Object>, @Nullable Object>>();
        var col = 0;
        for (var header : headers) {
            var title = header.title;
            if (header.width == 2) {
                columns.put(col++, rule -> rangeOf(rule.get(title)).get(SmartRulesTableReader.RANGE_RULE_MIN));
                columns.put(col++, rule -> rangeOf(rule.get(title)).get(SmartRulesTableReader.RANGE_RULE_MAX));
            } else {
                columns.put(col++, rule -> rule.get(title));
            }
        }
        return columns;
    }

    /**
     * Writes the titles of the columns, a range title merged over its two columns, and answers their count. A title
     * merged over the two columns of a range that is no longer one is unmerged: it would hide the next title. A title
     * merged down several rows stays merged down them.
     */
    private int writeConditionHeaders(IGridTable tableBody, SmartRulesView tableView) {
        var col = 0;
        var mergeRegions = new ArrayList<IGridRegion>();
        var ranges = rangeTitles(tableBody);
        for (var header : tableView.headers) {
            updateHeaderWidth(header, tableView.rules, ranges);
            var fromCol = col;
            for (var i = 0; i < header.width; i++) {
                createOrUpdateCell(tableBody, buildCellKey(col, 0), header.title);
                col++;
            }
            if (header.width > 1) {
                mergeRegions.add(new GridRegion(0, fromCol, titleHeight(tableBody, fromCol) - 1, col - 1));
            } else if (isUpdateMode()) {
                unmergeWiderTitle(tableBody, fromCol, mergeRegions);
            }
        }
        applyMergeRegions(tableBody, mergeRegions);
        return col;
    }

    /** How many rows the title at a column takes: the rows of a title merged down several, one otherwise. */
    private int titleHeight(IGridTable tableBody, int column) {
        if (!isUpdateMode()) {
            return 1;
        }
        var region = tableBody.getRegion();
        var merged = tableBody.getGrid().getRegionStartingAt(region.getLeft() + column, region.getTop());
        return merged == null ? 1 : GridRegionUtils.height(merged);
    }

    /**
     * Unmerges a title of one column merged over more columns. A title merged down several rows stays merged down
     * them, over its own column.
     */
    private void unmergeWiderTitle(IGridTable tableBody, int column, List<IGridRegion> mergeRegions) {
        var region = tableBody.getRegion();
        var merged = tableBody.getGrid().getRegionStartingAt(region.getLeft() + column, region.getTop());
        if (merged != null && GridRegionUtils.width(merged) > 1) {
            removeMergedRegions(tableBody, merged);
            if (GridRegionUtils.height(merged) > 1) {
                mergeRegions.add(new GridRegion(0, column, GridRegionUtils.height(merged) - 1, column));
            }
        }
    }

    /** The titles the table gives a range: a title over two columns. A new table gives none. */
    private Set<String> rangeTitles(IGridTable tableBody) {
        if (!isUpdateMode() || tableBody.getHeight() == 0) {
            return Set.of();
        }
        return SmartRulesTableReader.getConditionHeaders(LogicalTableHelper.logicalTable(tableBody.getRow(0)))
                .stream()
                .filter(header -> header.width == 2)
                .map(header -> header.title)
                .collect(Collectors.toSet());
    }

    /**
     * Takes a column for a range, two columns, when the first value a rule gives it is a range. A column no rule
     * gives a value keeps the columns the table gives it: a range without values is left out of a request.
     */
    private static void updateHeaderWidth(SmartRulesHeaderView header,
                                          List<LinkedHashMap<String, Object>> rules,
                                          Set<String> ranges) {
        var value = rules.stream().map(rule -> rule.get(header.title)).filter(Objects::nonNull).findFirst();
        if (value.isPresent() ? value.get() instanceof Map : ranges.contains(header.title)) {
            header.width = 2;
        }
    }

    public void append(SmartRulesAppend tableAppend) {
        requireUpdateModeToAppend();
        editing(() -> {
            var tableBody = getGridTable(IXlsTableNames.VIEW_BUSINESS);
            var headers = SmartRulesTableReader
                    .getConditionHeaders(LogicalTableHelper.logicalTable(tableBody.getRow(0)));
            var row = GridRegionUtils.height(tableBody.getRegion());
            for (var rule : tableAppend.getRules()) {
                writeRule(tableBody, row++, headers, rule);
            }
        });
    }

    @Override
    protected String getBusinessTableType(SmartRulesView tableView) {
        var type = SmartRulesView.TABLE_TYPE;
        return Boolean.TRUE.equals(tableView.collect) ? type + " " + IXlsTableNames.COLLECT : type;
    }
}
