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
                var range = value instanceof Map<?, ?> map ? map : Map.of();
                createOrUpdateCell(tableBody, buildCellKey(col++, row),
                        range.get(SmartRulesTableReader.RANGE_RULE_MIN));
                createOrUpdateCell(tableBody, buildCellKey(col++, row),
                        range.get(SmartRulesTableReader.RANGE_RULE_MAX));
            } else {
                createOrUpdateCell(tableBody, buildCellKey(col++, row), value);
            }
        }
    }

    /** Writes the titles of the columns, a range title merged over its two columns, and answers their count. */
    private int writeConditionHeaders(IGridTable tableBody, SmartRulesView tableView) {
        var col = 0;
        var mergeRegions = new ArrayList<IGridRegion>();
        for (var header : tableView.headers) {
            updateHeaderWidth(header, tableView.rules);
            var fromCol = col;
            for (var i = 0; i < header.width; i++) {
                createOrUpdateCell(tableBody, buildCellKey(col, 0), header.title);
                col++;
            }
            if (header.width > 1) {
                var mergeCondition = new GridRegion(0, fromCol, 0, col - 1);
                mergeRegions.add(mergeCondition);
            }
        }
        applyMergeRegions(tableBody, mergeRegions);
        return col;
    }

    private void updateHeaderWidth(SmartRulesHeaderView header, List<LinkedHashMap<String, Object>> rules) {
        for (var rule : rules) {
            var value = rule.get(header.title);
            if (value != null) {
                if (value instanceof Map) {
                    header.width = 2;
                }
                break;
            }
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
